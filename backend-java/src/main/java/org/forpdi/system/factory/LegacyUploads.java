package org.forpdi.system.factory;

import java.io.File;
import java.io.IOException;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.forpdi.core.company.Company;
import org.forpdi.core.user.User;
import org.forpdi.planning.fields.attachment.Attachment;
import org.forpdi.system.Archive;
import org.forpdi.system.ArchiveBS;
import org.forpdi.system.FileStorage;
import org.hibernate.criterion.Order;
import org.hibernate.criterion.Projections;
import org.hibernate.criterion.Restrictions;
import org.jboss.logging.Logger;

import br.com.caelum.vraptor.boilerplate.HibernateDAO;
import br.com.caelum.vraptor.boilerplate.SimpleLogicalDeletableEntity;

/**
 * Tira da pasta pública os anexos das versões anteriores, que tinham nomes previsíveis e abriam
 * sem login. Roda em toda inicialização, porque os arquivos podem ser copiados do servidor antigo
 * depois da primeira. O que já foi movido não entra mais na busca.
 */
class LegacyUploads {

	private static final Logger LOG = Logger.getLogger(LegacyUploads.class);
	private static final Pattern LINK = Pattern.compile("/upload/([^/]+)$");

	private final HibernateDAO dao;
	private final FileStorage published;
	private final FileStorage restricted;

	LegacyUploads(HibernateDAO dao, FileStorage published, FileStorage restricted) {
		this.dao = dao;
		this.published = published;
		this.restricted = restricted;
	}

	/** Registros que citam o mesmo arquivo da pasta pública. */
	private static class LegacyFile {
		/** Anexos do ForRisco: já têm registro próprio e usavam o nome original. */
		private final List<Archive> archives = new ArrayList<>();
		/** Anexos dos planos: só tinham o endereço do arquivo. */
		private final List<Attachment> attachments = new ArrayList<>();
	}

	/** O endereço da aplicação mudou de /forpdi para /plataforma-for, e os links gravados não acompanharam. */
	void renewLinks() {
		for (Class<? extends SimpleLogicalDeletableEntity> entity : ArchiveBS.CITING) {
			this.dao.execute(session -> session
					.createQuery("update " + entity.getName() + " set fileLink = replace(fileLink, :before, :after)"
							+ " where fileLink like :legacy")
					.setParameter("before", "/forpdi/api/file/").setParameter("after", "/plataforma-for/api/file/")
					.setParameter("legacy", "%/forpdi/api/file/%").executeUpdate());
		}
	}

	void move() {
		Map<String, LegacyFile> files = this.legacyFiles();
		if (files.isEmpty()) {
			return;
		}
		if (!this.published.canDelete()) {
			// Depois de copiado, o arquivo não entraria mais na busca e ficaria público para sempre.
			LOG.error("Os anexos antigos continuam na pasta pública, porque o sistema não tem permissão para"
					+ " alterá-la. Corrija a permissão e reinicie.");
			return;
		}
		int missing = 0;
		for (Map.Entry<String, LegacyFile> entry : files.entrySet()) {
			try {
				if (!this.move(entry.getKey(), entry.getValue())) {
					missing++;
				}
			} catch (IOException | RuntimeException ex) {
				LOG.errorf(ex, "O anexo antigo %s continua na pasta pública.", entry.getKey());
			}
		}
		if (missing > 0) {
			LOG.warnf("%s arquivos de anexos antigos não estão na pasta de uploads. Se você os copiar para lá,"
					+ " reinicie o sistema.", missing);
		}
	}

	private Map<String, LegacyFile> legacyFiles() {
		Map<String, LegacyFile> files = new LinkedHashMap<>();
		for (Archive archive : this.dao.findByCriteria(
				this.dao.newCriteria(Archive.class).add(Restrictions.isNull("storedName")), Archive.class)) {
			files.computeIfAbsent(archive.getName(), name -> new LegacyFile()).archives.add(archive);
		}
		for (Attachment attachment : this.dao.findByCriteria(this.dao.newCriteria(Attachment.class)
				.add(Restrictions.like("fileLink", "%/upload/%")).addOrder(Order.asc("id")), Attachment.class)) {
			Matcher link = LINK.matcher(attachment.getFileLink());
			if (link.find()) {
				files.computeIfAbsent(link.group(1), name -> new LegacyFile()).attachments.add(attachment);
			}
		}
		return files;
	}

	private boolean move(String name, LegacyFile records) throws IOException {
		File file = this.published.resolve(name);
		if (!file.isFile()) {
			return false;
		}
		this.adopt(records.archives, file);
		this.link(records.attachments, file);
		if (!this.isPicture(User.class, "picture", name) && !this.isPicture(Company.class, "logo", name)) {
			this.published.delete(name);
		}
		return true;
	}

	private void adopt(List<Archive> archives, File file) throws IOException {
		Set<Long> owners = new HashSet<>();
		for (Archive archive : archives) {
			if (archive.getCompany() != null) {
				owners.add(archive.getCompany().getId());
			}
		}
		for (Archive archive : archives) {
			archive.setStoredName(this.restricted.copyOf(file));
			if (owners.size() > 1) { // não há como saber de quem é o conteúdo
				archive.setCompany(null);
			}
			this.dao.persist(archive);
		}
	}

	/**
	 * A versão antiga reaproveitava o nome no disco depois de uma exclusão. Por isso, anexos com
	 * nomes diferentes, inclusive excluídos, podem citar o mesmo arquivo: cada nome recebe uma cópia.
	 */
	private void link(List<Attachment> attachments, File file) throws IOException {
		Set<Company> owners = new HashSet<>();
		Map<String, List<Attachment>> byName = new LinkedHashMap<>();
		for (Attachment attachment : attachments) {
			owners.add(attachment.getLevelInstance().getPlan().getParent().getCompany());
			byName.computeIfAbsent(attachment.getName(), name -> new ArrayList<>()).add(attachment);
		}
		if (owners.size() > 1) {
			LOG.warnf("O anexo antigo %s é citado por %s instituições e não será entregue.", file.getName(), owners.size());
		}
		for (List<Attachment> sameName : byName.values()) {
			Archive archive = new Archive();
			archive.setName(sameName.get(0).getName());
			archive.setStoredName(this.restricted.copyOf(file));
			archive.setOwnerSearched(true);
			archive.setDeleted(sameName.stream().allMatch(Attachment::isDeleted));
			archive.setCompany(owners.size() == 1 ? owners.iterator().next() : null);
			this.dao.persist(archive);
			for (Attachment attachment : sameName) {
				attachment.setFileLink(ArchiveBS.linkOf(archive));
				this.dao.persist(attachment);
			}
		}
	}

	/** Fotos e logotipos continuam públicos. */
	private boolean isPicture(Class<? extends Serializable> entity, String property, String name) {
		for (Object link : this.dao.newCriteria(entity).add(Restrictions.like(property, "%/" + name))
				.setProjection(Projections.property(property)).list()) {
			if (((String) link).endsWith("/" + name)) {
				return true;
			}
		}
		return false;
	}
}
