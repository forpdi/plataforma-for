package org.forpdi.system.factory;

import java.io.File;
import java.io.IOException;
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
import org.hibernate.Session;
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
	private static final Pattern LAST_SEGMENT = Pattern.compile("/([^/]+)$");
	/** Arquivos por transação: uma para cada arquivo levaria minutos em instalações grandes. */
	private static final int BATCH_SIZE = 200;

	private final HibernateDAO dao;
	private final FileStorage published;
	private final FileStorage restricted;
	private volatile boolean stopped;

	LegacyUploads(HibernateDAO dao, FileStorage published, FileStorage restricted) {
		this.dao = dao;
		this.published = published;
		this.restricted = restricted;
	}

	/** Anexo do ForRisco: já tem registro próprio e usava o nome original. */
	private static class LegacyArchive {
		private Long id;
		private Long companyId;
	}

	/** Anexo de um plano: só tinha o endereço do arquivo. */
	private static class LegacyAttachment {
		private Long id;
		private String name;
		private boolean deleted;
		private Long companyId;
	}

	/** Um registro que já tem a cópia na pasta privada e espera a exclusão do original. */
	private static class Copy {
		private final Long archiveId;
		private final String storedName;

		Copy(Long archiveId, String storedName) {
			this.archiveId = archiveId;
			this.storedName = storedName;
		}
	}

	/** Um arquivo da pasta pública e os registros que o citam. */
	private static class LegacyFile {
		private final String name;
		private final List<LegacyArchive> archives = new ArrayList<>();
		private final List<LegacyAttachment> attachments = new ArrayList<>();

		LegacyFile(String name) {
			this.name = name;
		}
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

	/** Para depois do lote atual. O que faltar é movido na próxima inicialização. */
	void stop() {
		this.stopped = true;
	}

	/** @return quantos arquivos continuam na pasta pública */
	int move() {
		Map<String, LegacyFile> cited = this.citedFiles();
		Map<String, List<Copy>> pending = this.pendingDeletions();
		pending.keySet().removeAll(cited.keySet()); // será copiado de novo antes de ser apagado
		if (!(cited.isEmpty() && pending.isEmpty()) && !this.published.canDelete()) {
			LOG.error("Os anexos antigos continuam na pasta pública, porque o sistema não tem permissão para"
					+ " alterá-la. Corrija a permissão e reinicie.");
			return cited.size() + pending.size();
		}
		Set<String> pictures = this.pictures();
		this.deletePublished(pending, pictures);
		List<LegacyFile> found = new ArrayList<>();
		for (LegacyFile file : cited.values()) {
			if (exists(this.published, file.name)) {
				found.add(file);
			}
		}
		if (found.size() < cited.size()) {
			LOG.warnf("%s arquivos de anexos antigos não estão na pasta de uploads. Se você os copiar para lá,"
					+ " reinicie o sistema.", cited.size() - found.size());
		}
		int moved = found.isEmpty() ? 0 : this.moveAll(found, pictures);
		int left = found.size() - moved + this.pendingDeletions().size();
		if (left > 0) {
			LOG.errorf("%s anexos antigos continuam na pasta pública. Corrija a causa e reinicie.", left);
		} else {
			LOG.info("Nenhum anexo antigo continua na pasta pública."); // o README manda procurar esta linha
		}
		return left;
	}

	private static boolean exists(FileStorage storage, String name) {
		try {
			return storage.resolve(name).isFile();
		} catch (IOException | RuntimeException ex) {
			return false;
		}
	}

	private int moveAll(List<LegacyFile> files, Set<String> pictures) {
		LOG.infof("Movendo %s anexos antigos para a pasta privada. O sistema só atende depois do fim.", files.size());
		int moved = 0;
		for (int start = 0; start < files.size() && !this.stopped; start += BATCH_SIZE) {
			List<LegacyFile> batch = files.subList(start, Math.min(start + BATCH_SIZE, files.size()));
			if (this.moveBatch(batch, pictures)) {
				moved += batch.size();
				continue;
			}
			for (LegacyFile file : batch) { // um registro com problema não pode prender os demais
				if (this.stopped) {
					break;
				}
				moved += this.moveBatch(List.of(file), pictures) ? 1 : 0;
			}
		}
		LOG.infof("%s de %s anexos antigos foram movidos.", moved, files.size());
		return moved;
	}

	private boolean moveBatch(List<LegacyFile> files, Set<String> pictures) {
		Map<String, List<Copy>> copies = new LinkedHashMap<>();
		try {
			this.dao.execute(session -> {
				try {
					for (LegacyFile file : files) {
						this.adopt(session, file, copies);
						this.link(session, file, copies);
					}
					this.sync(copies);
					session.flush();
				} catch (RuntimeException ex) {
					session.getTransaction().rollback(); // o DAO base deixaria a transação aberta
					copies.values().forEach(list -> list.forEach(copy -> this.delete(this.restricted, copy.storedName)));
					throw ex;
				} finally {
					session.clear();
				}
			});
		} catch (RuntimeException ex) {
			if (files.size() == 1) {
				LOG.errorf(ex, "O anexo antigo %s continua na pasta pública.", files.get(0).name);
			}
			// Se o erro foi na gravação final, o banco pode ter gravado: as cópias ficam onde estão.
			return false;
		}
		this.deletePublished(copies, pictures);
		return true;
	}

	/**
	 * Só roda depois que as cópias e os registros estão gravados. O que não for apagado agora, por
	 * erro ou porque o sistema parou, continua anotado e é apagado na próxima inicialização.
	 */
	private void deletePublished(Map<String, List<Copy>> published, Set<String> pictures) {
		List<Long> done = new ArrayList<>();
		published.forEach((name, copies) -> {
			if (!copies.stream().allMatch(copy -> exists(this.restricted, copy.storedName))) {
				LOG.errorf("O arquivo %s continua na pasta pública, porque a cópia dele não foi encontrada.", name);
			} else if (pictures.contains(name) || this.delete(this.published, name)) {
				copies.forEach(copy -> done.add(copy.archiveId));
			}
		});
		if (!done.isEmpty()) {
			this.dao.execute(session -> session
					.createQuery("update " + Archive.class.getName() + " set publishedName = null where id in (:ids)")
					.setParameterList("ids", done).executeUpdate());
		}
	}

	private Map<String, List<Copy>> pendingDeletions() {
		Map<String, List<Copy>> pending = new LinkedHashMap<>();
		this.dao.execute(session -> {
			for (Object row : session.createQuery("select publishedName, id, storedName from " + Archive.class.getName()
					+ " where publishedName is not null order by id").list()) {
				pending.computeIfAbsent((String) ((Object[]) row)[0], name -> new ArrayList<>())
						.add(new Copy((Long) ((Object[]) row)[1], (String) ((Object[]) row)[2]));
			}
		});
		return pending;
	}

	private boolean delete(FileStorage storage, String name) {
		try {
			storage.delete(name);
			return true;
		} catch (IOException | RuntimeException ex) {
			LOG.errorf(ex, "O arquivo %s não foi apagado. Uma nova tentativa será feita ao reiniciar.", name);
			return false;
		}
	}

	private String copy(LegacyFile file) {
		try {
			return this.restricted.copyOf(this.published.resolve(file.name));
		} catch (IOException ex) {
			throw new IllegalStateException("Não foi possível copiar o arquivo " + file.name, ex);
		}
	}

	private void sync(Map<String, List<Copy>> copies) {
		List<String> names = new ArrayList<>();
		copies.values().forEach(list -> list.forEach(copy -> names.add(copy.storedName)));
		try {
			this.restricted.sync(names);
		} catch (IOException ex) {
			throw new IllegalStateException("Não foi possível gravar as cópias no disco.", ex);
		}
	}

	private static void add(Map<String, List<Copy>> copies, LegacyFile file, Long archiveId, String storedName) {
		copies.computeIfAbsent(file.name, name -> new ArrayList<>()).add(new Copy(archiveId, storedName));
	}

	private void adopt(Session session, LegacyFile file, Map<String, List<Copy>> copies) {
		Set<Long> owners = new HashSet<>();
		file.archives.forEach(archive -> owners.add(archive.companyId));
		owners.remove(null);
		for (LegacyArchive archive : file.archives) {
			String storedName = this.copy(file);
			add(copies, file, archive.id, storedName);
			// Com mais de uma instituição, não há como saber de quem é o conteúdo.
			session.createQuery("update " + Archive.class.getName() + " set storedName = :storedName, publishedName = :publishedName"
					+ (owners.size() > 1 ? ", company = null" : "") + " where id = :id")
					.setParameter("storedName", storedName).setParameter("publishedName", file.name)
					.setParameter("id", archive.id).executeUpdate();
		}
	}

	/**
	 * A versão antiga reaproveitava o nome no disco depois de uma exclusão. Por isso, anexos com
	 * nomes diferentes, inclusive excluídos, podem citar o mesmo arquivo: cada nome recebe uma cópia.
	 */
	private void link(Session session, LegacyFile file, Map<String, List<Copy>> copies) {
		Set<Long> owners = new HashSet<>();
		Map<String, List<LegacyAttachment>> byName = new LinkedHashMap<>();
		for (LegacyAttachment attachment : file.attachments) {
			owners.add(attachment.companyId);
			byName.computeIfAbsent(attachment.name, name -> new ArrayList<>()).add(attachment);
		}
		if (owners.size() > 1) {
			LOG.warnf("O anexo antigo %s é citado por %s instituições e não será entregue.", file.name, owners.size());
		}
		byName.forEach((name, attachments) -> {
			Archive archive = new Archive();
			archive.setName(name);
			archive.setStoredName(this.copy(file));
			archive.setPublishedName(file.name);
			archive.setOwnerSearched(true);
			archive.setDeleted(attachments.stream().allMatch(attachment -> attachment.deleted));
			archive.setCompany(owners.size() == 1 ? session.load(Company.class, owners.iterator().next()) : null);
			session.save(archive);
			add(copies, file, archive.getId(), archive.getStoredName());
			List<Long> ids = new ArrayList<>();
			attachments.forEach(attachment -> ids.add(attachment.id));
			session.createQuery("update " + Attachment.class.getName() + " set fileLink = :link where id in (:ids)")
					.setParameter("link", ArchiveBS.linkOf(archive)).setParameterList("ids", ids).executeUpdate();
		});
	}

	private Map<String, LegacyFile> citedFiles() {
		Map<String, LegacyFile> files = new LinkedHashMap<>();
		this.dao.execute(session -> {
			for (Object row : session.createQuery("select a.id, a.name, c.id from " + Archive.class.getName()
					+ " a left join a.company c where a.storedName is null order by a.id").list()) {
				LegacyArchive archive = new LegacyArchive();
				archive.id = (Long) ((Object[]) row)[0];
				archive.companyId = (Long) ((Object[]) row)[2];
				files.computeIfAbsent((String) ((Object[]) row)[1], LegacyFile::new).archives.add(archive);
			}
			for (Object row : session.createQuery("select a.id, a.fileLink, a.name, a.deleted, m.company.id from "
					+ Attachment.class.getName() + " a join a.levelInstance l join l.plan p join p.parent m"
					+ " where a.fileLink like '%/upload/%' order by a.id").list()) {
				Object[] columns = (Object[]) row;
				Matcher name = LAST_SEGMENT.matcher((String) columns[1]);
				if (name.find()) {
					LegacyAttachment attachment = new LegacyAttachment();
					attachment.id = (Long) columns[0];
					attachment.name = (String) columns[2];
					attachment.deleted = (Boolean) columns[3];
					attachment.companyId = (Long) columns[4];
					files.computeIfAbsent(name.group(1), LegacyFile::new).attachments.add(attachment);
				}
			}
		});
		return files;
	}

	/** Fotos e logotipos continuam públicos. */
	private Set<String> pictures() {
		Set<String> names = new HashSet<>();
		this.dao.execute(session -> {
			List<Object> links = new ArrayList<>();
			links.addAll(session.createQuery("select picture from " + User.class.getName() + " where picture is not null").list());
			links.addAll(session.createQuery("select logo from " + Company.class.getName() + " where logo is not null").list());
			for (Object link : links) {
				Matcher name = LAST_SEGMENT.matcher((String) link);
				if (name.find()) {
					names.add(name.group(1));
				}
			}
		});
		return names;
	}
}
