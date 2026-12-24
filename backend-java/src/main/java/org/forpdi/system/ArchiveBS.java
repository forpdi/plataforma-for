package org.forpdi.system;

import org.forpdi.core.abstractions.BusinessRuleException;
import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;

import org.forpdi.core.company.CompanyDomain;
import org.forpdi.core.event.Current;
import org.forpdi.core.properties.SystemConfigs;
import org.forpdi.planning.fields.attachment.Attachment;
import org.forrisco.core.item.FieldItem;
import org.forrisco.core.item.FieldSubItem;
import org.forrisco.core.item.PlanRiskItemField;
import org.forrisco.core.item.PlanRiskSubItemField;
import org.forrisco.core.process.Process;
import org.hibernate.criterion.Criterion;
import org.hibernate.criterion.Projections;
import org.hibernate.criterion.Restrictions;
import org.jboss.logging.Logger;


import br.com.caelum.vraptor.boilerplate.HibernateBusiness;
import br.com.caelum.vraptor.boilerplate.SimpleLogicalDeletableEntity;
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
	private static final Pattern SITE = Pattern.compile("^https?://[^/]+");
	/** Entidades que têm um fileLink. */
	public static final List<Class<? extends SimpleLogicalDeletableEntity>> CITING = Arrays.asList(Attachment.class,
			Process.class, FieldItem.class, FieldSubItem.class, PlanRiskItemField.class, PlanRiskSubItemField.class);
	private static final String LINK_PREFIX = "/plataforma-for/api/file/";
	private static final Pattern LINK = Pattern.compile("^" + LINK_PREFIX + "(\\d{1,18})$");

	@Inject
	@Current
	private CompanyDomain domain;

	private final Set<String> released = new LinkedHashSet<>();

	public Archive store(UploadedFile upload) throws IOException {
		if (this.domain == null) {
			throw new BusinessRuleException("Não há instituição definida para este endereço.");
		}
		String storedName = privateStorage().store(upload.getFileName(), upload.getFile(), MAX_FILE_SIZE);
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
	 * Anota que um registro deixou de citar o anexo. Uma edição exclui os campos e grava outros com
	 * os mesmos links, por isso o arquivo só é apagado depois, em {@link #deleteReleased()}.
	 */
	public void release(String link) {
		if (link != null) {
			this.released.add(SITE.matcher(link).replaceFirst(""));
		}
	}

	/** Chame no fim da operação, com as alterações já gravadas. */
	public void deleteReleased() {
		for (String link : this.released) {
			this.deleteIfUnused(link);
		}
		this.released.clear();
	}

	/** Exclui o anexo e o arquivo dele, se nenhum registro o citar. */
	public void deleteIfUnused(String link) {
		Archive archive = this.retrieveByLink(link);
		if (archive == null || this.isInUse(archive)) {
			return;
		}
		archive.setDeleted(true);
		this.persist(archive);
		try {
			if (archive.getStoredName() != null) {
				privateStorage().delete(archive.getStoredName());
			}
		} catch (IOException ex) {
			LOGGER.warnf(ex, "O arquivo do anexo %s não foi apagado do disco.", archive.getId());
		}
	}

	private boolean isInUse(Archive archive) {
		if (this.exists(Process.class, Restrictions.eq("file", archive))) {
			return true;
		}
		// O link pode ter ou não o endereço do site.
		Criterion citation = Restrictions.like("fileLink", "%/file/" + archive.getId());
		return CITING.stream().anyMatch(entity -> this.exists(entity, citation));
	}

	private boolean exists(Class<? extends SimpleLogicalDeletableEntity> entity, Criterion filter) {
		return (Long) this.dao.newCriteria(entity).add(filter).add(Restrictions.eq("deleted", false))
				.setProjection(Projections.rowCount()).uniqueResult() > 0;
	}

	/**
	 * Localiza o conteúdo no disco.
	 *
	 * @return o arquivo, ou null se for de uma versão anterior e ainda não tiver sido encontrado
	 */
	public File fileOf(Archive archive) throws IOException {
		return archive.getStoredName() == null ? null : privateStorage().resolve(archive.getStoredName());
	}

	public static FileStorage privateStorage() {
		return new FileStorage(SystemConfigs.getConfig("store.files", null));
	}
}
