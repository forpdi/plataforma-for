package org.forpdi.system;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;

import org.forpdi.testes.Cenario;
import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class PDFgenerateTest {

	@Rule
	public Cenario cenario = new Cenario();
	@Rule
	public TemporaryFolder pasta = new TemporaryFolder();

	@After
	public void limpar() {
		System.clearProperty("store.pdfs");
	}

	@Test
	public void cadaExportacaoUsaUmaPastaPropriaQueEhApagadaNoFim() throws Exception {
		System.setProperty("store.pdfs", pasta.getRoot().getPath());
		PDFgenerate primeira = cenario.executarBS(PDFgenerate.class);
		PDFgenerate segunda = cenario.executarBS(PDFgenerate.class);
		File daPrimeira = primeira.workspace();
		assertEquals(pasta.getRoot(), daPrimeira.getParentFile());
		assertEquals("A mesma exportação reaproveita a pasta", daPrimeira, primeira.workspace());
		assertNotEquals(daPrimeira, segunda.workspace());

		Files.write(new File(daPrimeira, "parcial.pdf").toPath(), new byte[] { 1 });
		primeira.cleanWorkspace();
		assertFalse(daPrimeira.exists());
		assertTrue("Não apaga a de outra requisição", segunda.workspace().exists());
	}
}
