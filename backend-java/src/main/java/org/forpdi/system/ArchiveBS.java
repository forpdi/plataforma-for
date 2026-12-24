package org.forpdi.system;

import org.forpdi.core.abstractions.BusinessRuleException;
import java.io.File;
import java.io.IOException;
import java.io.Serializable;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.servlet.ServletContext;

import org.forpdi.core.company.CompanyDomain;
import org.forpdi.core.event.Current;
import org.forpdi.core.properties.SystemConfigs;
import org.forpdi.planning.fields.attachment.Attachment;
import org.forrisco.core.item.FieldItem;
import org.forrisco.core.item.FieldSubItem;
import org.forrisco.core.item.PlanRiskItemField;
import org.forrisco.core.item.PlanRiskSubItemField;
import org.forrisco.core.process.Process;
import org.hibernate.Criteria;
import org.hibernate.criterion.Criterion;
import org.hibernate.criterion.Projections;
import org.hibernate.criterion.Restrictions;
import org.jboss.logging.Logger;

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
	private static final int MAX_NAME_LENGTH = 250;
	private static final Logger LOGGER = Logger.getLogger(ArchiveBS.class);
	private static final List<Class<? extends Serializable>> ITEM_FIELDS = Arrays.asList(FieldItem.class, FieldSubItem.class,
			PlanRiskItemField.class, PlanRiskSubItemField.class);
	private static final String LINK_PREFIX = "/plataforma-for/api/file/";
	private static final Pattern LINK = Pattern.compile("^" + LINK_PREFIX + "(\\d{1,18})$");

	@Inject
	@Current
	private CompanyDomain domain;

	public Archive store(UploadedFile upload) throws IOException {
		if (this.domain == null) {
			throw new BusinessRuleException("Não há instituição definida para este endereço.");
		}
		String storedName = this.privateStorage().store(upload.getFileName(), upload.getFile(), MAX_FILE_SIZE);
		// O banco não aceita caracteres fora do plano básico, como os emojis.
		String name = upload.getFileName().replaceAll("[\\x{10000}-\\x{10FFFF}]", "");
		Archive archive = new Archive();
		archive.setName(name.length() > MAX_NAME_LENGTH ? name.substring(name.length() - MAX_NAME_LENGTH) : name);
		archive.setStoredName(storedName);
		archive.setCompany(this.domain.getCompany());
		this.persist(archive);
		return archive;
	}

	/**
	 * Recupera um anexo da instituição atual. A posse nunca é deduzida aqui: os links dos
	 * campos são texto livre, e qualquer instituição poderia citar o anexo de outra.
	 *
	 * @return o anexo, ou null se não existir ou pertencer a outra instituição
	 */
	public Archive retrieve(Long id) {
		if (id == null || this.domain == null) {
			return null;
		}
		return (Archive) this.dao.newCriteria(Archive.class).add(Restrictions.eq("id", id))
				.add(Restrictions.eq("company", this.domain.getCompany())).add(Restrictions.eq("deleted", false))
				.uniqueResult();
	}

	/** Endereço, sem o do site, que entrega o anexo a quem participa da instituição dele. */
	public static String linkOf(Archive archive) {
		return LINK_PREFIX + archive.getId();
	}

	public static boolean isLink(String link) {
		return link != null && LINK.matcher(link).matches();
	}

	/** Recupera o anexo da instituição atual a partir de {@link #linkOf(Archive)}, ou null. */
	public Archive retrieveByLink(String link) {
		Matcher matcher = LINK.matcher(link == null ? "" : link);
		return matcher.matches() ? this.retrieve(Long.valueOf(matcher.group(1))) : null;
	}

	/**
	 * Exclui o anexo e o arquivo dele, se nenhum registro da instituição os citar. O arquivo das
	 * versões anteriores fica, porque o nome original pode ser o de outro anexo.
	 */
	public void deleteIfUnused(String link) {
		Archive archive = this.retrieveByLink(link);
		if (archive == null || this.isInUse(archive)) {
			return;
		}
		archive.setDeleted(true);
		this.persist(archive);
		try {
			if (archive.getStoredName() != null) {
				this.privateStorage().delete(archive.getStoredName());
			}
		} catch (IOException ex) {
			LOGGER.warnf(ex, "O arquivo do anexo %s não foi apagado do disco.", archive.getId());
		}
	}

	private boolean isInUse(Archive archive) {
		if (this.isCited(Attachment.class, archive, Restrictions.eq("deleted", false))
				|| this.isCited(Process.class, archive, null)) {
			return true;
		}
		for (Class<? extends Serializable> field : ITEM_FIELDS) {
			if (this.isCited(field, archive, null)) {
				return true;
			}
		}
		return false;
	}

	/** O link pode ter ou não o endereço do site. */
	private boolean isCited(Class<? extends Serializable> entity, Archive archive, Criterion filter) {
		Criteria criteria = this.dao.newCriteria(entity).add(Restrictions.like("fileLink", "%/file/" + archive.getId()))
				.setProjection(Projections.rowCount());
		return (Long) (filter == null ? criteria : criteria.add(filter)).uniqueResult() > 0;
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
}
