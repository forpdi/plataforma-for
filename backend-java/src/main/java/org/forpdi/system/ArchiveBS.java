package org.forpdi.system;

import org.forpdi.core.abstractions.BusinessRuleException;
import java.io.File;
import java.io.IOException;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.servlet.ServletContext;

import org.forpdi.core.company.Company;
import org.forpdi.core.company.CompanyDomain;
import org.forpdi.core.event.Current;
import org.forpdi.core.properties.SystemConfigs;
import org.forrisco.core.item.FieldItem;
import org.forrisco.core.item.FieldSubItem;
import org.forrisco.core.item.PlanRiskItemField;
import org.forrisco.core.item.PlanRiskSubItemField;
import org.forrisco.core.process.Process;
import org.hibernate.Criteria;
import org.hibernate.criterion.Projections;
import org.hibernate.criterion.Restrictions;

import com.controladora.base.Controladora;

import br.com.caelum.vraptor.boilerplate.HibernateBusiness;
import br.com.caelum.vraptor.observer.upload.UploadedFile;

/**
 * Anexos privados. Ficam fora da pasta publicada pelo servidor web e só são
 * entregues à instituição que os enviou.
 */
@RequestScoped
public class ArchiveBS extends HibernateBusiness {

	public static final long MAX_FILE_SIZE = 5L * 1024 * 1024;
	private static final int MAX_NAME_LENGTH = 255;

	@Inject
	@Current
	private CompanyDomain domain;

	public Archive store(UploadedFile upload) throws IOException {
		if (this.domain == null) {
			throw new BusinessRuleException("Não há instituição definida para este endereço.");
		}
		String storedName = this.privateStorage().store(upload.getFileName(), upload.getFile(), MAX_FILE_SIZE);
		String name = upload.getFileName();
		Archive archive = new Archive();
		archive.setName(name.length() > MAX_NAME_LENGTH ? name.substring(name.length() - MAX_NAME_LENGTH) : name);
		archive.setStoredName(storedName);
		archive.setCompany(this.domain.getCompany());
		this.persist(archive);
		return archive;
	}

	/**
	 * Recupera um anexo da instituição atual.
	 *
	 * @return o anexo, ou null se não existir ou pertencer a outra instituição
	 */
	public Archive retrieve(Long id) {
		Archive archive = this.exists(id, Archive.class);
		if (archive == null || archive.isDeleted() || this.domain == null) {
			return null;
		}
		Company company = this.domain.getCompany();
		if (archive.getCompany() == null) {
			// Anexo de uma versão anterior: pertence a quem já o utiliza.
			if (!this.isUsedBy(archive, company)) {
				return null;
			}
			archive.setCompany(company);
			this.persist(archive);
		}
		return archive.getCompany().getId().equals(company.getId()) ? archive : null;
	}

	/** Localiza o conteúdo no disco. Os anexos antigos ficam na pasta de uploads, com o nome original. */
	public File fileOf(Archive archive) throws IOException {
		if (archive.getStoredName() != null) {
			return this.privateStorage().resolve(archive.getStoredName());
		}
		ServletContext context = this.request.getServletContext();
		return new FileStorage(context.getInitParameter(Controladora.URL_UPLOAD_FILE)).resolve(archive.getName());
	}

	private FileStorage privateStorage() {
		return new FileStorage(SystemConfigs.getConfig("store.files", null));
	}

	private boolean isUsedBy(Archive archive, Company company) {
		Criteria process = this.dao.newCriteria(Process.class).add(Restrictions.eq("company", company))
				.add(Restrictions.eq("file", archive));
		if (this.hasRows(process)) {
			return true;
		}
		return this.isLinked(archive, company, FieldItem.class, "item", "policy")
				|| this.isLinked(archive, company, FieldSubItem.class, "subitem", "item", "policy")
				|| this.isLinked(archive, company, PlanRiskItemField.class, "planRiskItem", "planRisk", "policy")
				|| this.isLinked(archive, company, PlanRiskSubItemField.class, "planRiskSubItem", "planRiskItem",
						"planRisk", "policy");
	}

	private boolean isLinked(Archive archive, Company company, Class<? extends java.io.Serializable> type,
			String... path) {
		Criteria criteria = this.dao.newCriteria(type)
				.add(Restrictions.like("fileLink", "%/file/" + archive.getId()));
		String owner = null;
		for (String association : path) {
			criteria.createAlias(owner == null ? association : owner + "." + association, association);
			owner = association;
		}
		return this.hasRows(criteria.add(Restrictions.eq(owner + ".company", company)));
	}

	private boolean hasRows(Criteria criteria) {
		return ((Long) criteria.setProjection(Projections.rowCount()).uniqueResult()) > 0;
	}
}
