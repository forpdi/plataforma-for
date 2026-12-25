package org.forpdi.system;

import org.forpdi.core.abstractions.BusinessRuleException;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Armazenamento de arquivos enviados por usuários. O nome em disco é sempre
 * gerado aqui: nada do que vem da requisição entra no caminho do arquivo.
 */
public class FileStorage {

	/** Assinaturas aceitas por extensão. Sem assinatura, o conteúdo não é verificado. */
	private static final Map<String, byte[][]> ALLOWED_TYPES;

	static {
		byte[] zip = { 'P', 'K', 3, 4 };
		byte[] ole = { (byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0 };
		byte[] jpeg = { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF };
		byte[] pdf = { '%', 'P', 'D', 'F' };
		byte[] tiffLe = { 'I', 'I', 0x2A, 0 };
		byte[] tiffBe = { 'M', 'M', 0, 0x2A };
		byte[] jp2 = { 0, 0, 0, 0x0C, 'j', 'P' };

		Map<String, byte[][]> types = new HashMap<>();
		types.put("png", new byte[][] { { (byte) 0x89, 'P', 'N', 'G' } });
		types.put("gif", new byte[][] { { 'G', 'I', 'F', '8' } });
		types.put("jpg", new byte[][] { jpeg });
		types.put("jpeg", new byte[][] { jpeg });
		types.put("bmp", new byte[][] { { 'B', 'M' } });
		types.put("tif", new byte[][] { tiffLe, tiffBe });
		types.put("tiff", new byte[][] { tiffLe, tiffBe });
		types.put("jp2", new byte[][] { jp2 });
		types.put("jpg2", new byte[][] { jp2 });
		types.put("psd", new byte[][] { { '8', 'B', 'P', 'S' } });
		types.put("ai", new byte[][] { pdf, { '%', '!', 'P', 'S' } });
		types.put("pdf", new byte[][] { pdf });
		for (String office : Arrays.asList("docx", "xlsx", "pptx", "ppsx", "odt", "ods", "odp", "zip")) {
			types.put(office, new byte[][] { zip });
		}
		for (String office : Arrays.asList("doc", "xls", "ppt")) {
			types.put(office, new byte[][] { ole });
		}
		types.put("rtf", new byte[][] { { '{', '\\', 'r', 't', 'f' } });
		for (String other : Arrays.asList("txt", "csv", "mp3", "wav", "wma", "ogg", "aac", "avi", "mov", "wmv", "mp4",
				"flv", "mkv", "rar", "7z", "tar", "gz", "bz2")) {
			types.put(other, new byte[0][]);
		}
		ALLOWED_TYPES = Collections.unmodifiableMap(types);
	}

	private static final int SIGNATURE_LENGTH = 16;
	private static final Set<String> IMAGES = Collections.unmodifiableSet(
			new HashSet<>(Arrays.asList("png", "gif", "jpg", "jpeg", "bmp", "tif", "tiff", "jp2", "jpg2")));

	private final File baseDir;

	public FileStorage(String baseDir) {
		if (baseDir == null || baseDir.trim().isEmpty()) {
			throw new IllegalStateException("O diretório de arquivos não está configurado.");
		}
		this.baseDir = new File(baseDir);
	}

	/**
	 * Grava o conteúdo com um nome aleatório.
	 *
	 * @param originalName nome informado pelo usuário, usado só para obter a extensão
	 * @param maxBytes     tamanho máximo aceito
	 * @return nome do arquivo gravado
	 * @throws IllegalArgumentException se o tipo, o conteúdo ou o tamanho não forem aceitos
	 */
	public String store(String originalName, InputStream content, long maxBytes) throws IOException {
		String extension = extensionOf(originalName);
		byte[][] signatures = ALLOWED_TYPES.get(extension);
		if (signatures == null) {
			throw new BusinessRuleException("Tipo de arquivo não permitido.");
		}
		Files.createDirectories(this.baseDir.toPath());
		String storedName = UUID.randomUUID().toString() + "." + extension;
		Path target = this.resolve(storedName).toPath();
		boolean stored = false;
		try {
			copy(content, target, signatures, maxBytes);
			stored = true;
		} finally {
			if (!stored) {
				Files.deleteIfExists(target);
			}
		}
		return storedName;
	}

	private static void copy(InputStream content, Path target, byte[][] signatures, long maxBytes)
			throws IOException {
		byte[] header = new byte[SIGNATURE_LENGTH];
		int headerLength = 0;
		int read;
		while (headerLength < header.length
				&& (read = content.read(header, headerLength, header.length - headerLength)) != -1) {
			headerLength += read;
		}
		if (!matches(header, headerLength, signatures)) {
			throw new BusinessRuleException("O conteúdo do arquivo não corresponde à extensão.");
		}
		long total = headerLength;
		try (OutputStream out = Files.newOutputStream(target, StandardOpenOption.CREATE_NEW)) {
			out.write(header, 0, headerLength);
			byte[] buffer = new byte[8192];
			while ((read = content.read(buffer)) != -1) {
				total += read;
				if (total > maxBytes) {
					break;
				}
				out.write(buffer, 0, read);
			}
		}
		if (total > maxBytes) {
			throw new BusinessRuleException("O arquivo excede o tamanho máximo permitido.");
		}
	}

	private static boolean matches(byte[] header, int length, byte[][] signatures) {
		if (signatures.length == 0) {
			return true;
		}
		for (byte[] signature : signatures) {
			if (length >= signature.length
					&& Arrays.equals(signature, Arrays.copyOf(header, signature.length))) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Localiza um arquivo já gravado.
	 *
	 * @throws IllegalArgumentException se o nome apontar para fora do diretório
	 */
	public File resolve(String storedName) throws IOException {
		if (storedName == null || storedName.isEmpty() || storedName.indexOf(0) >= 0
				|| storedName.indexOf('/') >= 0 || storedName.indexOf('\\') >= 0
				|| storedName.equals(".") || storedName.equals("..")) {
			throw new BusinessRuleException("Nome de arquivo inválido.");
		}
		File file = new File(this.baseDir, storedName);
		if (!file.getCanonicalFile().getParentFile().equals(this.baseDir.getCanonicalFile())) {
			throw new BusinessRuleException("Nome de arquivo inválido.");
		}
		return file;
	}

	/**
	 * Os arquivos da pasta, pelo nome que têm no disco: cada caractere da chave é um byte dele. Um
	 * servidor antigo sem UTF-8 gravava nomes que não podem ser lidos como texto.
	 */
	public Map<String, Path> list() throws IOException {
		Map<String, Path> files = new HashMap<>();
		if (!this.baseDir.exists()) {
			return files;
		}
		try (DirectoryStream<Path> paths = Files.newDirectoryStream(this.baseDir.toPath())) {
			for (Path path : paths) {
				if (Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
					files.put(nameOnDisk(path), path);
				}
			}
		} catch (DirectoryIteratorException ex) {
			throw ex.getCause();
		}
		return files;
	}

	/** O endereço file: é montado com os bytes do nome, e não com o texto. */
	private static String nameOnDisk(Path path) {
		String encoded = path.toUri().getRawPath();
		return URLDecoder.decode(encoded.substring(encoded.lastIndexOf('/') + 1).replace("+", "%2B"),
				StandardCharsets.ISO_8859_1);
	}

	/** Copia um arquivo das versões anteriores com um nome aleatório, sem conferir o tipo nem o tamanho. */
	public String copyOf(Path legacy) throws IOException {
		Files.createDirectories(this.baseDir.toPath());
		String storedName = UUID.randomUUID().toString() + ".antigo";
		Files.copy(legacy, this.resolve(storedName).toPath());
		return storedName;
	}

	/** Copia uma imagem das versões anteriores com o nome indicado. Se falhar, não deixa nada na pasta. */
	public void copyAs(Path legacy, String storedName) throws IOException {
		Path copy = this.resolve(storedName).toPath();
		try {
			Files.copy(legacy, copy);
			this.sync(Collections.singleton(storedName));
		} catch (IOException ex) {
			Files.deleteIfExists(copy);
			throw ex;
		}
	}

	/** Garante que os arquivos estão no disco, e não só na memória, onde sumiriam em uma queda de energia. */
	public void sync(Collection<String> storedNames) throws IOException {
		for (String storedName : storedNames) {
			sync(this.resolve(storedName).toPath());
		}
		sync(this.baseDir.toPath()); // os nomes dos arquivos ficam na pasta
	}

	private static void sync(Path path) throws IOException {
		try (FileChannel channel = FileChannel.open(path, StandardOpenOption.READ)) {
			channel.force(true);
		}
	}

	/** Apagar um arquivo exige permissão na pasta, e não nele. */
	public boolean canDelete() {
		return Files.isWritable(this.baseDir.toPath()) || !this.baseDir.exists();
	}

	public boolean delete(String storedName) throws IOException {
		return Files.deleteIfExists(this.resolve(storedName).toPath());
	}

	/** Apaga um arquivo devolvido por {@link #list()}. */
	public void delete(Path listed) throws IOException {
		if (!this.baseDir.toPath().equals(listed.getParent())) {
			throw new BusinessRuleException("Nome de arquivo inválido.");
		}
		Files.deleteIfExists(listed);
	}

	public static boolean isImage(String name) {
		return IMAGES.contains(extensionOf(name));
	}

	private static String extensionOf(String name) {
		int dot = name == null ? -1 : name.lastIndexOf('.');
		return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
	}
}
