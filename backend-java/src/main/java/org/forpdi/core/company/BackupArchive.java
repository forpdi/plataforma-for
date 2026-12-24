package org.forpdi.core.company;

import org.forpdi.core.abstractions.BusinessRuleException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Lê um arquivo de backup, que é um zip com um JSON por entidade, sem gravar nada em disco. */
class BackupArchive {

	static final int MAX_ENTRIES = 100;
	static final long MAX_CONTENT_SIZE = 200L * 1024 * 1024;

	private static final Pattern ENTRY_NAME = Pattern.compile("([A-Za-z]{1,60})\\.json");

	private final Map<String, byte[]> contents = new HashMap<>();

	/**
	 * @throws IllegalArgumentException se o arquivo não tiver o formato esperado ou for grande demais
	 */
	static BackupArchive read(InputStream input) throws IOException {
		return read(input, MAX_CONTENT_SIZE);
	}

	static BackupArchive read(InputStream input, long maxContentSize) throws IOException {
		BackupArchive archive = new BackupArchive();
		long remaining = maxContentSize;
		byte[] file = input.readAllBytes(); // o servidor limita o tamanho do envio
		try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(file))) {
			for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
				Matcher name = ENTRY_NAME.matcher(entry.getName());
				if (!name.matches() || archive.contents.size() >= MAX_ENTRIES) {
					throw new BusinessRuleException("O arquivo não é um backup válido.");
				}
				byte[] content = readEntry(zip, remaining);
				remaining -= content.length;
				archive.contents.put(name.group(1), content);
			}
		}
		if (archive.contents.isEmpty()) {
			throw new BusinessRuleException("O arquivo não é um backup válido.");
		}
		if (countEntries(file) != archive.contents.size()) {
			throw new BusinessRuleException("O arquivo está incompleto. Exporte os planos de novo.");
		}
		return archive;
	}

	/** O total de arquivos que o zip informa nos últimos 22 bytes, ou -1 se ele terminar antes: a leitura acima não percebe isso. */
	private static int countEntries(byte[] file) {
		ByteBuffer end = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN);
		int start = file.length - ZipInputStream.ENDHDR;
		return start >= 0 && end.getInt(start) == ZipInputStream.ENDSIG ? end.getShort(start + ZipInputStream.ENDTOT) : -1;
	}

	/** O tamanho declarado no zip não é confiável, por isso conta os bytes à medida que descompacta. */
	private static byte[] readEntry(InputStream zip, long limit) throws IOException {
		ByteArrayOutputStream output = new ByteArrayOutputStream();
		byte[] buffer = new byte[8192];
		for (int read = zip.read(buffer); read >= 0; read = zip.read(buffer)) {
			if (output.size() + read > limit) {
				throw new BusinessRuleException("O conteúdo do backup excede o tamanho permitido.");
			}
			output.write(buffer, 0, read);
		}
		return output.toByteArray();
	}

	/** JSON com os registros da entidade, ou uma lista vazia se o backup não a tiver. Só pode ser lido uma vez. */
	String json(Class<?> entity) {
		String json = this.preview(entity);
		this.contents.remove(entity.getSimpleName()); // libera a memória
		return json;
	}

	/** Como {@link #json(Class)}, mas ainda permite outra leitura. */
	String preview(Class<?> entity) {
		byte[] content = this.contents.get(entity.getSimpleName());
		return content == null ? "[]" : new String(content, StandardCharsets.UTF_8);
	}
}
