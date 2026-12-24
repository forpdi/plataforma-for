package org.forpdi.system.factory;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.forpdi.core.company.Company;
import org.forpdi.core.user.User;
import org.forpdi.planning.fields.attachment.Attachment;
import org.forpdi.planning.structure.StructureLevelInstance;
import org.forpdi.system.Archive;
import org.forpdi.system.ArchiveBS;
import org.forpdi.system.FileStorage;
import org.hibernate.Session;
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
	private static final Pattern LAST_SEGMENT = Pattern.compile("/([^/]+)$");
	/** O nome que a tela dava ao anexo de um plano: o nível em que ele foi enviado e a posição. */
	private static final Pattern LEVEL_FILE = Pattern.compile("^levelinstance-(\\d{1,18})_");
	/** Arquivos por transação: uma para cada arquivo levaria minutos em instalações grandes. */
	private static final int BATCH_SIZE = 200;
	/** Como um servidor antigo podia gravar o nome no disco. Em US_ASCII, cada acento virava "?". */
	private static final Charset[] DISK_CHARSETS = { StandardCharsets.UTF_8, StandardCharsets.ISO_8859_1,
			StandardCharsets.US_ASCII };
	private static final Pattern NOT_ASCII = Pattern.compile("(?:[^\\x00-\\x7F]|\\?)+");

	private final HibernateDAO dao;
	private final FileStorage published;
	private final FileStorage restricted;
	/** Os arquivos da pasta pública, pelo nome no disco (ver {@link FileStorage#list()}). */
	private Map<String, Path> files = new HashMap<>();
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

	/** Os registros que citam um nome ou, depois de {@link #locate}, um arquivo da pasta pública. */
	private static class LegacyFile {
		private final String name;
		/** Os nomes que os registros citam. Pode haver mais de um se o servidor antigo trocou os acentos. */
		private final Set<String> cited = new LinkedHashSet<>();
		private final List<LegacyArchive> archives = new ArrayList<>();
		private final List<LegacyAttachment> attachments = new ArrayList<>();
		/** Instituições que podem ter gravado o arquivo. Com mais de uma, não há como saber de quem ele é. */
		private final Set<Long> owners = new HashSet<>();
		/** Outras versões do mesmo nome, que nenhum registro cita. Saem da pasta junto com o arquivo. */
		private final List<String> spares = new ArrayList<>();
		/** Não dá para saber de qual instituição é o conteúdo. */
		private boolean disputed;

		LegacyFile(String name) {
			this.name = name;
		}

		private Company owner(Session session) {
			return this.owners.size() == 1 ? session.load(Company.class, this.owners.iterator().next()) : null;
		}

		/** A versão antiga apagava o arquivo ao excluir o anexo: ele não está faltando. */
		private boolean isAbandoned() {
			return this.archives.isEmpty() && this.attachments.stream().allMatch(attachment -> attachment.deleted);
		}

		/** O registro que cada instituição recebeu do {@link OwnerlessRecords}: o nome é o mesmo, e elas já abriam o arquivo. */
		private boolean isSeparated() {
			return this.cited.size() == 1 && this.attachments.isEmpty()
					&& this.archives.stream().map(archive -> archive.companyId).collect(Collectors.toSet()).containsAll(this.owners);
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
		try {
			this.files = this.published.list();
		} catch (IOException | RuntimeException ex) {
			LOG.error("Não foi possível procurar os anexos antigos na pasta pública. Corrija a causa e reinicie.", ex);
			return cited.size() + pending.size();
		}
		Set<String> unclear = new HashSet<>();
		Set<String> pictures = this.pictures(unclear);
		Map<String, LegacyFile> found = new LinkedHashMap<>();
		int left = this.locate(cited.values(), found, pictures, unclear);
		if (!(found.isEmpty() && pending.isEmpty()) && !this.published.canDelete()) {
			LOG.error("Os anexos antigos continuam na pasta pública, porque o sistema não tem permissão para"
					+ " alterá-la. Corrija a permissão e reinicie.");
			return left + found.size() + pending.size();
		}
		pending.keySet().removeAll(found.keySet()); // será copiado de novo antes de ser apagado
		this.deletePublished(pending, pictures);
		int moved = found.isEmpty() ? 0 : this.moveAll(new ArrayList<>(found.values()), pictures);
		left += found.size() - moved + this.pendingDeletions().size();
		if (left > 0) {
			LOG.errorf("%s anexos antigos continuam na pasta pública. Corrija a causa e reinicie.", left);
		} else {
			LOG.info("Nenhum anexo antigo continua na pasta pública."); // o README manda procurar esta linha
		}
		return left;
	}

	/**
	 * Reúne em "found" os registros pelo arquivo do disco que eles citam.
	 *
	 * @return quantos arquivos podem ser de um anexo, sem que dê para ter certeza
	 */
	private int locate(Collection<LegacyFile> cited, Map<String, LegacyFile> found, Set<String> pictures,
			Set<String> unclear) {
		Set<String> doubtful = new HashSet<>();
		List<LegacyFile> missing = new ArrayList<>();
		Map<String, LegacyFile> spares = new LinkedHashMap<>();
		Map<String, Set<Long>> owners = new HashMap<>();
		Map<String, Integer> contenders = new HashMap<>();
		cited.forEach(record -> this.namesOnDisk(record.name).forEach(name -> contenders.merge(name, 1, Integer::sum)));
		for (LegacyFile record : cited) {
			List<String> names = this.namesOnDisk(record.name);
			// Um arquivo que também pode ser de outro nome, ou de uma imagem, só serve se não houver um próprio.
			names.sort(Comparator.comparing(name -> contenders.get(name) > 1 || pictures.contains(name)));
			if (names.isEmpty()) {
				missing.add(record);
				continue;
			}
			if (!Collections.disjoint(names, unclear)) {
				doubtful.addAll(names);
				LOG.errorf("Há mais de um arquivo com o nome %s na pasta pública, e não dá para saber qual é a foto ou o"
						+ " logotipo e qual é o anexo antigo. Troque a imagem no sistema, retire da pasta só a antiga e reinicie.",
						record.name);
				continue;
			}
			LegacyFile file = found.computeIfAbsent(names.get(0), LegacyFile::new);
			file.cited.add(record.name);
			file.archives.addAll(record.archives);
			file.attachments.addAll(record.attachments);
			names.subList(1, names.size()).forEach(name -> spares.putIfAbsent(name, file));
			for (String name : names) {
				Set<Long> companies = owners.computeIfAbsent(name, key -> new HashSet<>());
				record.archives.forEach(archive -> companies.add(archive.companyId));
				record.attachments.forEach(attachment -> companies.add(attachment.companyId));
			}
		}
		for (LegacyFile file : found.values()) {
			file.owners.addAll(owners.get(file.name));
			file.owners.remove(null);
			Long uploader = file.owners.size() > 1 ? this.uploaderOf(file.name) : null;
			if (file.owners.remove(uploader)) {
				LOG.warnf("O anexo antigo %s é da instituição %s. Ele não abrirá nas outras que o citam, %s, por importação de um"
						+ " plano: envie o arquivo de novo nelas.", this.display(file.name), uploader, file.owners);
				file.owners.clear();
				file.owners.add(uploader);
			} else if (file.owners.size() > 1 && !file.isSeparated()) {
				file.disputed = true;
				LOG.warnf("O anexo antigo %s é citado por %s instituições e não será entregue.", this.display(file.name),
						file.owners.size());
			} else if (file.cited.size() > 1) {
				LOG.warnf("Os anexos antigos %s estavam no mesmo arquivo, porque o servidor antigo trocava os acentos."
						+ " Todos abrem com o conteúdo do último enviado.", String.join(", ", file.cited));
			}
		}
		spares.keySet().removeAll(found.keySet());
		spares.keySet().removeAll(pictures);
		spares.forEach((name, file) -> file.spares.add(name));

		Map<String, List<String>> alike = new HashMap<>();
		for (String name : this.files.keySet()) {
			if (!found.containsKey(name) && !spares.containsKey(name) && !pictures.contains(name)) {
				alike.computeIfAbsent(withoutAccents(name), key -> new ArrayList<>()).add(name);
			}
		}
		int absent = 0;
		for (LegacyFile record : missing) {
			List<String> names = alike.getOrDefault(withoutAccents(record.name), List.of());
			absent += names.isEmpty() && !record.isAbandoned() ? 1 : 0;
			for (String name : names) {
				doubtful.add(name);
				LOG.errorf("O arquivo %s da pasta pública pode ser o anexo antigo %s, com o nome em outra codificação."
						+ " Confira o conteúdo, corrija o nome ou retire o arquivo e reinicie.",
						this.files.get(name).getFileName(), record.name);
			}
		}
		if (absent > 0) {
			LOG.warnf("%s arquivos de anexos antigos não estão na pasta de uploads. Se você os copiar para lá,"
					+ " reinicie o sistema.", absent);
		}
		return doubtful.size();
	}

	/** @return a instituição do nível em que o anexo foi enviado, ou null se o nome não disser */
	private Long uploaderOf(String name) {
		Matcher level = LEVEL_FILE.matcher(name);
		return level.find() ? (Long) this.dao.newCriteria(StructureLevelInstance.class).add(Restrictions.eq("id", Long.valueOf(level.group(1))))
				.createAlias("plan", "plan").createAlias("plan.parent", "macro").setProjection(Projections.property("macro.company.id"))
				.uniqueResult() : null;
	}

	/** Os nomes que o arquivo pode ter no disco e que existem na pasta, do mais novo ao mais antigo. */
	private List<String> namesOnDisk(String name) {
		Set<String> names = new LinkedHashSet<>();
		for (Charset charset : DISK_CHARSETS) {
			names.add(new String(name.getBytes(charset), StandardCharsets.ISO_8859_1));
		}
		names.retainAll(this.files.keySet());
		List<String> found = new ArrayList<>(names);
		found.sort(Comparator.comparingLong(this::modified).reversed());
		return found;
	}

	private long modified(String name) {
		try {
			return Files.getLastModifiedTime(this.files.get(name)).toMillis();
		} catch (IOException ex) {
			return 0;
		}
	}

	private static String withoutAccents(String name) {
		return NOT_ASCII.matcher(name).replaceAll("?");
	}

	private boolean isCopied(Copy copy) {
		try {
			return this.restricted.resolve(copy.storedName).isFile();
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
						this.keepSpares(session, file, copies);
					}
					this.sync(copies);
					session.flush();
				} catch (RuntimeException ex) {
					session.getTransaction().rollback(); // o DAO base deixaria a transação aberta
					copies.values().forEach(list -> list.forEach(this::discard));
					throw ex;
				} finally {
					session.clear();
				}
			});
		} catch (RuntimeException ex) {
			if (files.size() == 1) {
				LOG.errorf(ex, "O anexo antigo %s continua na pasta pública.", this.display(files.get(0).name));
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
			if (!copies.stream().allMatch(this::isCopied)) {
				LOG.errorf("O arquivo %s continua na pasta pública, porque a cópia dele não foi encontrada.",
						this.display(name));
			} else if (pictures.contains(name) || this.deleteOriginal(name)) {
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

	private boolean deleteOriginal(String name) {
		Path original = this.files.get(name);
		if (original == null) {
			return true; // já foi apagado
		}
		try {
			this.published.delete(original);
			return true;
		} catch (IOException | RuntimeException ex) {
			LOG.errorf(ex, "O arquivo %s não foi apagado. Uma nova tentativa será feita ao reiniciar.", this.display(name));
			return false;
		}
	}

	private void discard(Copy copy) {
		try {
			this.restricted.delete(copy.storedName);
		} catch (IOException | RuntimeException ex) {
			LOG.errorf(ex, "A cópia %s não é usada e não foi apagada.", copy.storedName);
		}
	}

	private String display(String name) {
		Path path = this.files.get(name);
		return path == null ? name : path.getFileName().toString();
	}

	private String copy(String name) {
		try {
			return this.restricted.copyOf(this.files.get(name));
		} catch (IOException ex) {
			throw new IllegalStateException("Não foi possível copiar o arquivo " + this.display(name), ex);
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

	private static void add(Map<String, List<Copy>> copies, String name, Long archiveId, String storedName) {
		copies.computeIfAbsent(name, key -> new ArrayList<>()).add(new Copy(archiveId, storedName));
	}

	private void adopt(Session session, LegacyFile file, Map<String, List<Copy>> copies) {
		for (LegacyArchive archive : file.archives) {
			String storedName = this.copy(file.name);
			add(copies, file.name, archive.id, storedName);
			session.createQuery("update " + Archive.class.getName() + " set storedName = :storedName, publishedName = :publishedName"
					+ (file.disputed ? ", company = null" : "") + " where id = :id")
					.setParameter("storedName", storedName).setParameter("publishedName", file.name)
					.setParameter("id", archive.id).executeUpdate();
		}
	}

	/**
	 * A versão antiga reaproveitava o nome no disco depois de uma exclusão. Por isso, anexos com
	 * nomes diferentes, inclusive excluídos, podem citar o mesmo arquivo: cada nome recebe uma cópia.
	 */
	private void link(Session session, LegacyFile file, Map<String, List<Copy>> copies) {
		Company owner = file.owner(session);
		Map<List<Object>, List<LegacyAttachment>> records = new LinkedHashMap<>();
		for (LegacyAttachment attachment : file.attachments) {
			boolean own = owner != null && owner.getId().equals(attachment.companyId);
			records.computeIfAbsent(List.of(attachment.name, own), key -> new ArrayList<>()).add(attachment);
		}
		records.forEach((key, attachments) -> {
			Archive archive = new Archive();
			archive.setName((String) key.get(0));
			archive.setStoredName(this.copy(file.name));
			archive.setPublishedName(file.name);
			archive.setOwnerSearched(true);
			archive.setDeleted(attachments.stream().allMatch(attachment -> attachment.deleted));
			archive.setCompany((Boolean) key.get(1) ? owner : null);
			session.save(archive);
			add(copies, file.name, archive.getId(), archive.getStoredName());
			List<Long> ids = new ArrayList<>();
			attachments.forEach(attachment -> ids.add(attachment.id));
			session.createQuery("update " + Attachment.class.getName() + " set fileLink = :link where id in (:ids)")
					.setParameter("link", ArchiveBS.linkOf(archive)).setParameterList("ids", ids).executeUpdate();
		});
	}

	/**
	 * O servidor antigo mudou de codificação e há duas versões do mesmo nome. Os registros ficam com a
	 * mais nova. A outra sai da pasta pública e não é entregue a ninguém, mas não se perde.
	 */
	private void keepSpares(Session session, LegacyFile file, Map<String, List<Copy>> copies) {
		for (String spare : file.spares) {
			Archive archive = new Archive();
			archive.setName(file.cited.iterator().next());
			archive.setStoredName(this.copy(spare));
			archive.setPublishedName(spare);
			archive.setOwnerSearched(true);
			session.save(archive);
			add(copies, spare, archive.getId(), archive.getStoredName());
			LOG.warnf("Há mais de um arquivo com o nome %s. A outra versão foi guardada, sem instituição, no registro %s"
					+ " de fpdi_archive.", archive.getName(), archive.getId());
		}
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

	/**
	 * Fotos e logotipos continuam públicos. São os nomes no disco.
	 *
	 * @param unclear recebe os que têm mais de uma versão: uma delas pode ser um anexo
	 */
	private Set<String> pictures(Set<String> unclear) {
		Set<String> names = new HashSet<>();
		this.dao.execute(session -> {
			List<Object> links = new ArrayList<>();
			links.addAll(session.createQuery("select picture from " + User.class.getName() + " where picture is not null").list());
			links.addAll(session.createQuery("select logo from " + Company.class.getName() + " where logo is not null").list());
			for (Object link : links) {
				Matcher name = LAST_SEGMENT.matcher((String) link);
				if (name.find()) {
					List<String> versions = this.namesOnDisk(name.group(1));
					names.addAll(versions);
					if (versions.size() > 1) {
						unclear.addAll(versions);
					}
				}
			}
		});
		return names;
	}
}
