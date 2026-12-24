package org.forpdi.system;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class FileStorageTest {

	private static final byte[] PNG = { (byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10 };

	@Rule
	public TemporaryFolder pasta = new TemporaryFolder();
	private FileStorage storage;
	private File base;

	@Before
	public void preparar() throws IOException {
		this.base = new File(pasta.getRoot(), "uploads");
		this.storage = new FileStorage(base.getPath());
	}

	private String gravar(String nome, byte[] conteudo, long maximo) throws IOException {
		return storage.store(nome, new ByteArrayInputStream(conteudo), maximo);
	}

	private void assertRecusado(String nome, byte[] conteudo, long maximo) throws IOException {
		try {
			gravar(nome, conteudo, maximo);
		} catch (IllegalArgumentException ex) {
			String[] gravados = base.list();
			assertEquals("Não sobra arquivo parcial", 0, gravados == null ? 0 : gravados.length);
			return;
		}
		fail("Deveria recusar " + nome);
	}

	@Test
	public void gravaComNomeAleatorioDentroDaPasta() throws IOException {
		String nome = gravar("../../foto.PNG", PNG, 1024);
		assertTrue(nome, nome.matches("[0-9a-f-]{36}[.]png"));
		assertArrayEquals(PNG, Files.readAllBytes(new File(base, nome).toPath()));
	}

	@Test
	public void recusaExtensoesPerigosas() throws IOException {
		byte[] conteudo = "<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8);
		for (String nome : new String[] { "app.war", "a.jsp", "a.html", "a.svg", "a.xml", "a.png.jsp", "a", "", null }) {
			assertRecusado(nome, conteudo, 1024);
		}
	}

	@Test
	public void recusaConteudoQueNaoCorrespondeAExtensao() throws IOException {
		assertRecusado("foto.png", "<html></html>".getBytes(StandardCharsets.UTF_8), 1024);
	}

	@Test
	public void recusaArquivoMaiorQueOLimite() throws IOException {
		assertRecusado("foto.png", PNG, PNG.length - 1);
	}

	@Test
	public void naoResolveCaminhosForaDaPasta() throws IOException {
		String nulo = "a" + (char) 0 + "b";
		for (String nome : new String[] { "..", ".", "", "../x", "a/b", "a\\b", "/etc/passwd", nulo, null }) {
			try {
				storage.resolve(nome);
			} catch (IllegalArgumentException ex) {
				continue;
			}
			fail("Deveria recusar " + nome);
		}
	}

	@Test
	public void removeSomenteArquivosDaPasta() throws IOException {
		String nome = gravar("foto.png", PNG, 1024);
		assertTrue(storage.delete(nome));
		assertFalse(storage.delete(nome));
	}

	@Test
	public void reconheceImagensPelaExtensao() {
		assertTrue(FileStorage.isImage("Foto.PNG"));
		for (String nome : new String[] { "ata.pdf", "foto.png.zip", "foto", "pagina.svg", null }) {
			assertFalse(nome, FileStorage.isImage(nome));
		}
	}

	@Test
	public void soApagaArquivosDaPropriaPasta() throws IOException {
		gravar("foto.png", PNG, 1024);
		java.nio.file.Path listado = storage.list().values().iterator().next();
		try {
			storage.delete(listado.resolveSibling("..").resolve("outro.png"));
			fail("Deveria recusar um arquivo de outra pasta");
		} catch (IllegalArgumentException esperado) {
			// recusado
		}
		storage.delete(listado);
		assertTrue(storage.list().isEmpty());
	}

	@Test
	public void gravarNoDiscoAvisaSeUmaCopiaNaoExiste() throws IOException {
		String nome = gravar("foto.png", PNG, 1024);
		storage.sync(java.util.Arrays.asList(nome));
		try {
			storage.sync(java.util.Arrays.asList(nome, "sumiu.antigo"));
			fail("Deveria avisar que a cópia não existe");
		} catch (IOException esperado) {
			// o original não pode ser apagado
		}
	}
}
