package org.forpdi.system.factory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.forpdi.core.company.CompanyDomain;
import org.forpdi.system.FileStorage;
import org.hibernate.query.Query;
import org.jboss.logging.Logger;

import br.com.caelum.vraptor.boilerplate.HibernateDAO;
import jakarta.persistence.metamodel.EntityType;
import jakarta.persistence.metamodel.SingularAttribute;

/**
 * Dá um nome aleatório às imagens das versões anteriores, que continuam na pasta pública. Os nomes trocados ficam anotados
 * junto dos anexos. Roda em toda inicialização, porque os arquivos, o banco ou um backup antigos podem ser devolvidos
 * depois da primeira. A imagem que não puder mudar continua a aparecer com o nome antigo: nenhum original é apagado
 * enquanto algum texto ainda puder citá-lo.
 */
public class LegacyPictures {

	static final String HISTORY = ".imagens-antigas";
	private static final Logger LOG = Logger.getLogger(LegacyPictures.class);
	private static final String PHOTO = PictureCitations.PHOTO;
	private static final String RANDOM_PHOTO = PHOTO + "[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}(?![\\w-])";
	/** A foto de perfil não tinha extensão. */
	private static final Pattern LEGACY_PHOTO = Pattern.compile("(?!" + RANDOM_PHOTO + ")" + PHOTO + "[\\w-]*");
	/** A imagem de um texto só tinha o que vinha depois do primeiro ponto do nome, ou nada. */
	private static final Pattern LEGACY_TEXT_IMAGE = Pattern.compile("-(?:\\.[^/\\t\\r\\n]*)?");
	/** Os tipos que o Apache publica (plataforma-for.conf). */
	private static final Pattern PUBLISHED = Pattern.compile("(?i).*\\.(png|jpe?g|jpg2|jp2|gif|bmp|tiff?|webp|avif|svg|ico)", Pattern.DOTALL);
	/** O começo de uma imagem com outra extensão, como .jfif, ou sem nenhuma. */
	private static final Map<Pattern, String> SIGNATURES = Map.of(Pattern.compile("\\x89PNG"), "png", Pattern.compile("GIF8"), "gif",
			Pattern.compile("\\xFF\\xD8\\xFF"), "jpg", Pattern.compile("(?s)RIFF.{4}WEBP"), "webp", Pattern.compile("(?s).{4}ftypavi[fs]"), "avif",
			Pattern.compile("(?s)BM.{4}\\x00{4}"), "bmp", Pattern.compile("II\\*\\x00|MM\\x00\\*"), "tif", Pattern.compile("\\x00\\x00\\x01\\x00"), "ico",
			Pattern.compile("(?s)\\s*(?:<\\?xml.*?)?<svg"), "svg");
	private static final int SIGNATURE_LENGTH = 1024;
	/** Tabelas grandes são lidas em partes. */
	private static final int PAGE_SIZE = 200;

	private final HibernateDAO dao;
	private final FileStorage published;
	private final FileStorage restricted;
	private volatile boolean stopped;

	LegacyPictures(HibernateDAO dao, FileStorage published, FileStorage restricted) {
		this.dao = dao;
		this.published = published;
		this.restricted = restricted;
	}

	/** Os campos de texto de uma entidade, que pode ter mais de um campo no id. */
	private static class Texts {
		private final String entity;
		private final List<String> ids = new ArrayList<>();
		private final List<String> fields = new ArrayList<>();

		Texts(EntityType<?> entity) {
			this.entity = entity.getJavaType().getName();
			for (SingularAttribute<?, ?> field : entity.getSingularAttributes()) {
				if (field.isId()) {
					this.ids.add(field.getName() + (field.isAssociation() ? ".id" : ""));
				} else if (field.getJavaType() == String.class) {
					this.fields.add(field.getName());
				}
			}
		}

		/** Os campos do id vêm primeiro. */
		String query(boolean hasLast) {
			return "select " + Stream.concat(this.ids.stream(), this.fields.stream()).map(field -> "t." + field).collect(Collectors.joining(", "))
					+ " from " + this.entity + " t where "
					+ this.fields.stream().map(field -> "t." + field + " like '%upload%'").collect(Collectors.joining(" or ", "(", ")"))
					+ (hasLast ? " and t." + this.ids.get(0) + " > :last" : "")
					+ " order by " + this.ids.stream().map(field -> "t." + field).collect(Collectors.joining(", "));
		}

		String idOf(Object[] row) {
			return Stream.of(row).limit(this.ids.size()).map(String::valueOf).collect(Collectors.joining(", "));
		}

		String update(String field) {
			return "update " + this.entity + " t set t." + field + " = :text where " + IntStream.range(0, this.ids.size())
					.mapToObj(i -> "t." + this.ids.get(i) + " = :id" + i).collect(Collectors.joining(" and "));
		}
	}

	/** Troca, em um texto que chega de um backup antigo deste servidor, os endereços das imagens que já mudaram de nome. */
	public static UnaryOperator<String> renewer(HibernateDAO dao, FileStorage published, FileStorage restricted) throws IOException {
		Map<String, String> names = history(restricted);
		Set<String> files = published.list().keySet();
		// Uma imagem que não mudou pode ter um nome que começa como o de outra.
		Set<String> known = files.stream().map(LegacyPictures::decode).filter(name -> name.startsWith("-")).collect(Collectors.toSet());
		known.addAll(names.keySet());
		names.values().retainAll(files);
		if (names.isEmpty()) {
			return UnaryOperator.identity();
		}
		PictureCitations citations = new PictureCitations(names, known, hosts(dao));
		return text -> citations.replace(text, new HashSet<>());
	}

	/** Para antes do próximo registro. O que faltar é feito na próxima inicialização. */
	void stop() {
		this.stopped = true;
	}

	/** @return quantas imagens continuam com o nome antigo */
	int rename() throws IOException {
		Map<String, Path> originals = this.originals();
		if (!originals.isEmpty() && !this.published.canDelete()) {
			LOG.errorf("%s imagens antigas continuam com o nome antigo, porque o sistema não tem permissão para alterar a pasta"
					+ " pública. Corrija a permissão e reinicie.", originals.size());
			return originals.size();
		}
		Map<String, String> names = history(this.restricted);
		Set<String> copied = this.copy(originals, names);
		names.values().retainAll(this.published.list().keySet());
		if (!names.isEmpty()) {
			copied.removeAll(this.relink(new PictureCitations(names, originals.keySet(), hosts(this.dao)), copied));
		}
		int renamed = 0;
		for (String name : this.stopped ? Set.<String>of() : copied) {
			renamed += this.delete(name, originals.get(name)) ? 1 : 0;
		}
		this.report(renamed, originals.size() - renamed);
		return originals.size() - renamed;
	}

	private void report(int renamed, int left) {
		if (renamed > 0) {
			LOG.infof("%s imagens antigas ganharam um nome aleatório.", renamed);
		}
		if (left > 0 && !this.stopped) {
			LOG.errorf("%s imagens antigas continuam com o nome antigo. A causa está nas linhas acima: corrija-a e reinicie.", left);
		}
	}

	/** Os arquivos com nomes das versões anteriores, pelo nome que os registros citam. */
	private Map<String, Path> originals() throws IOException {
		Map<String, Path> originals = new HashMap<>();
		for (Map.Entry<String, Path> file : this.published.list().entrySet()) {
			String name = decode(file.getKey());
			if (LEGACY_PHOTO.matcher(name).matches()
					|| LEGACY_TEXT_IMAGE.matcher(name).matches() && extensionOf(name, file.getValue()) != null) {
				originals.put(name, file.getValue());
			}
		}
		return originals;
	}

	/**
	 * Os nomes no disco vêm com um caractere por byte. Um servidor antigo sem UTF-8 gravava "?" no lugar dos acentos ou outra
	 * codificação, e esses também ficam com "?": veja {@link PictureCitations}.
	 */
	private static String decode(String nameOnDisk) {
		try {
			return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(nameOnDisk.getBytes(StandardCharsets.ISO_8859_1))).toString();
		} catch (CharacterCodingException ex) {
			return nameOnDisk.replaceAll("[^\\x00-\\x7F]", "?");
		}
	}

	/** @return uma extensão que o Apache publica, ou null se o arquivo não for uma imagem */
	private static String extensionOf(String name, Path file) throws IOException {
		Matcher extension = PUBLISHED.matcher(name);
		if (extension.matches()) {
			return extension.group(1).toLowerCase(Locale.ROOT);
		}
		if (!Files.isReadable(file)) {
			return null;
		}
		try (InputStream content = Files.newInputStream(file)) {
			String start = new String(content.readNBytes(SIGNATURE_LENGTH), StandardCharsets.ISO_8859_1);
			return SIGNATURES.entrySet().stream().filter(type -> type.getKey().matcher(start).lookingAt())
					.map(Map.Entry::getValue).findFirst().orElse(null);
		}
	}

	/** Os nomes já trocados, do antigo para o novo. Uma queda de energia pode ter cortado uma linha. */
	private static Map<String, String> history(FileStorage restricted) throws IOException {
		Map<String, String> names = new HashMap<>();
		Path history = restricted.resolve(HISTORY).toPath();
		if (Files.exists(history)) {
			new String(Files.readAllBytes(history), StandardCharsets.UTF_8).lines().map(line -> line.split("\t"))
					.filter(columns -> columns.length == 2).forEach(columns -> names.put(columns[0], columns[1]));
		}
		return names;
	}

	/**
	 * O nome é anotado antes da cópia, e o original só é apagado no fim: uma interrupção não perde nada, e a cópia já feita
	 * é aproveitada na próxima vez.
	 *
	 * @return as imagens que têm uma cópia
	 */
	private Set<String> copy(Map<String, Path> originals, Map<String, String> names) {
		Set<String> copied = new HashSet<>();
		for (Map.Entry<String, Path> original : originals.entrySet()) {
			String name = original.getKey();
			if (this.stopped) {
				break;
			}
			try {
				if (!this.isCopy(original.getValue(), names.get(name))) {
					String storedName = name.startsWith(PHOTO) ? PHOTO + UUID.randomUUID()
							: UUID.randomUUID() + "." + extensionOf(name, original.getValue());
					this.note(name, storedName);
					this.published.copyAs(original.getValue(), storedName);
					names.put(name, storedName);
				}
				copied.add(name);
			} catch (IOException ex) {
				names.remove(name);
				LOG.errorf(ex, "A imagem antiga %s não pôde ser copiada.", name);
			}
		}
		return copied;
	}

	private void note(String name, String storedName) throws IOException {
		Path history = this.restricted.resolve(HISTORY).toPath();
		Files.createDirectories(history.getParent());
		Files.writeString(history, System.lineSeparator() + name + "\t" + storedName, StandardOpenOption.CREATE,
				StandardOpenOption.APPEND, StandardOpenOption.SYNC);
	}

	private boolean isCopy(Path original, String storedName) throws IOException {
		Path copy = storedName == null ? null : this.published.resolve(storedName).toPath();
		return copy != null && Files.exists(copy) && Files.mismatch(original, copy) == -1;
	}

	/** @return os nomes que algum registro continua citando, ou pode estar citando */
	private Set<String> relink(PictureCitations citations, Set<String> copied) {
		Set<String> kept = new HashSet<>();
		for (Texts texts : this.texts()) {
			List<Object[]> page = this.citing(texts, null);
			while (!page.isEmpty()) {
				for (Object[] row : page) {
					if (this.stopped) {
						return kept;
					}
					this.relink(texts, row, citations, copied, kept);
				}
				page = texts.ids.size() > 1 ? List.of() : this.citing(texts, page.get(page.size() - 1)[0]);
			}
		}
		return kept;
	}

	private void relink(Texts texts, Object[] row, PictureCitations citations, Set<String> copied, Set<String> kept) {
		for (int i = 0; i < texts.fields.size(); i++) {
			String text = (String) row[texts.ids.size() + i];
			if (text == null) {
				continue;
			}
			String field = texts.fields.get(i);
			Set<String> found = new HashSet<>();
			String changed = citations.replace(text, found);
			Set<String> unrecognized = PictureCitations.mentioned(changed, copied);
			if (!unrecognized.isEmpty()) {
				LOG.errorf("O campo %s do registro %s de %s cita as imagens antigas %s de um jeito que não foi reconhecido ou pelo"
						+ " endereço de outro servidor. Insira-as de novo no texto.", field, texts.idOf(row), texts.entity, unrecognized);
			}
			kept.addAll(unrecognized);
			if (!found.isEmpty() && !this.update(texts, field, row, changed, found)) {
				kept.addAll(found);
			}
		}
	}

	/** Os endereços deste servidor. Uma imagem de outro pode ter o mesmo nome. */
	private static Set<String> hosts(HibernateDAO dao) {
		Set<String> hosts = new HashSet<>();
		dao.execute(session -> {
			for (Object host : session.createQuery("select d.host from " + CompanyDomain.class.getName() + " d").list()) {
				hosts.add(String.valueOf(host).replaceFirst(":\\d+$", "").toLowerCase(Locale.ROOT));
			}
		});
		return hosts;
	}

	/** Todos os textos do banco: o editor é usado em muitos campos, dos dois módulos. */
	private List<Texts> texts() {
		List<Texts> texts = new ArrayList<>();
		this.dao.execute(session -> session.getSessionFactory().getMetamodel().getEntities().stream().map(Texts::new)
				.filter(entity -> !entity.fields.isEmpty()).forEach(texts::add));
		return texts;
	}

	/** Os próximos registros que citam algo da pasta pública. */
	private List<Object[]> citing(Texts texts, Object last) {
		List<Object[]> rows = new ArrayList<>();
		this.dao.execute(session -> {
			Query<?> query = session.createQuery(texts.query(last != null));
			if (texts.ids.size() == 1) {
				query.setMaxResults(PAGE_SIZE);
			}
			if (last != null) {
				query.setParameter("last", last);
			}
			for (Object row : query.list()) {
				rows.add((Object[]) row);
			}
		});
		return rows;
	}

	private boolean update(Texts texts, String field, Object[] row, String text, Set<String> found) {
		try {
			this.dao.execute(session -> {
				try {
					Query<?> update = session.createQuery(texts.update(field)).setParameter("text", text);
					for (int i = 0; i < texts.ids.size(); i++) {
						update.setParameter("id" + i, row[i]);
					}
					update.executeUpdate();
				} catch (RuntimeException ex) {
					session.getTransaction().rollback(); // o DAO base deixaria a transação aberta
					throw ex;
				}
			});
			return true;
		} catch (RuntimeException ex) {
			LOG.errorf(ex, "O campo %s do registro %s de %s continua com as imagens antigas %s. Se o texto estiver no tamanho máximo,"
					+ " diminua-o.", field, texts.idOf(row), texts.entity, found);
			return false;
		}
	}

	private boolean delete(String name, Path original) {
		try {
			this.published.delete(original);
			return true;
		} catch (IOException ex) {
			LOG.errorf(ex, "A imagem antiga %s já foi trocada, mas o arquivo com o nome antigo não pôde ser apagado.", name);
			return false;
		}
	}
}
