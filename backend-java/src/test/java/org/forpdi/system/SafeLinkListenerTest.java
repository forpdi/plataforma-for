package org.forpdi.system;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.File;
import java.util.UUID;

import org.forpdi.core.company.Company;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.planning.fields.FieldsController;
import org.forpdi.planning.fields.attachment.Attachment;
import org.forpdi.planning.structure.StructureLevelInstance;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.forpdi.testes.Resposta;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class SafeLinkListenerTest {

	@Rule
	public Cenario cenario = new Cenario();
	@Rule
	public TemporaryFolder pasta = new TemporaryFolder();

	private Massa massa;
	private StructureLevelInstance nivel;

	@Before
	public void preparar() {
		cenario.parametroDeContexto("ARQUIVO_UPLOAD_FORPDI", pasta.getRoot().getPath());
		cenario.parametroDeContexto("ARQUIVO_DOWNLOAD_FORPDI", "/upload");
		Company a = cenario.instituicao("A");
		cenario.em(cenario.dominio(a, "a.edu.br"));
		User gerente = cenario.membro("gerente@a.edu.br", a, AccessLevels.MANAGER);
		massa = new Massa(cenario, a, gerente);
		nivel = massa.um(StructureLevelInstance.class);
		cenario.como(gerente);
	}

	@Test
	public void soAceitaCaminhosRelativosEHttp() {
		for (String link : new String[] { "", "/upload/a.pdf", "https://a.edu.br/x:y", "http://a.edu.br", "#/plan?a=b:c",
				"plan/1" }) {
			assertTrue(link, SafeLinkListener.isSafe(link));
		}
		for (String link : new String[] { "javascript:x", "JavaScript:x", " javascript:x", "java\nscript:x", "java\tscript:x",
				"data:text/html,x", "vbscript:x", "file:///x" }) {
			assertFalse(link, SafeLinkListener.isSafe(link));
		}
	}

	@Test
	public void bancoRecusaLinkExecutavelMasPermiteExcluirOAntigo() {
		Attachment anexo = massa.um(Attachment.class);
		cenario.dao().execute(session -> session
				.createSQLQuery("update " + Attachment.TABLE + " set fileLink = 'javascript:x' where id = " + anexo.getId())
				.executeUpdate());
		cenario.novaRequisicao();
		Attachment gravado = cenario.dao().exists(anexo.getId(), Attachment.class);
		gravado.setDeleted(true);
		cenario.dao().persist(gravado);

		cenario.novaRequisicao();
		gravado = cenario.dao().exists(anexo.getId(), Attachment.class);
		assertTrue(gravado.isDeleted());
		gravado.setFileLink("javascript:y");
		try {
			cenario.dao().persist(gravado);
			fail("Gravou um link executável");
		} catch (IllegalArgumentException ex) {
			assertEquals("O endereço do link não é válido.", ex.getMessage());
		}
	}

	private Resposta anexar(String link) {
		Attachment anexo = new Attachment();
		anexo.setName("anexo.pdf");
		anexo.setFileLink(link);
		anexo.setLevelInstance(nivel);
		return cenario.executar(FieldsController.class, "saveAttachment", anexo);
	}

	private Long anexado(String link) {
		Resposta resposta = anexar(link);
		assertTrue(resposta.toString(), resposta.sucesso());
		return resposta.dados().getAsJsonObject().get("id").getAsLong();
	}

	@Test
	public void anexoSoApontaParaArquivoEnviado() {
		for (String link : new String[] { "javascript:x", "https://outro.br/a.pdf", "/upload/../../etc/passwd",
				"/upload/a/b.pdf", null }) {
			assertEquals(link, 400, anexar(link).status());
		}
	}

	@Test
	public void arquivoSoEhApagadoQuandoNinguemMaisOUtiliza() throws Exception {
		String nomeDoArquivo = UUID.randomUUID() + ".pdf";
		String nomeDaFoto = UUID.randomUUID() + ".png";
		File arquivo = pasta.newFile(nomeDoArquivo);
		File foto = pasta.newFile(nomeDaFoto);
		Long primeiro = anexado("/upload/" + nomeDoArquivo);
		Long segundo = anexado("/upload/" + nomeDoArquivo);
		User dono = cenario.usuario("outra@pessoa.br", AccessLevels.NONE);
		dono.setPicture("https://a.edu.br/upload/" + nomeDaFoto);
		cenario.dao().persist(dono);
		Long daFoto = anexado("/upload/" + nomeDaFoto);

		assertTrue(cenario.executar(FieldsController.class, "deleteAttachment", primeiro).sucesso());
		assertTrue("Ainda usado pelo segundo anexo", arquivo.exists());
		assertTrue(cenario.enviarJson(FieldsController.class, "deleteListOfAttachment",
				"{\"attachmentList\":{\"list\":[" + segundo + "," + daFoto + "],\"total\":2}}").sucesso());
		assertFalse(arquivo.exists());
		assertTrue("A foto de outra pessoa continua", foto.exists());
	}

	@Test
	public void arquivoDeVersaoAnteriorNaoEhApagado() throws Exception {
		File antigo = pasta.newFile("ata.pdf");
		assertTrue(cenario.executar(FieldsController.class, "deleteAttachment", anexado("/upload/ata.pdf")).sucesso());
		assertTrue("O nome original pode ser o de um anexo de outra instituição", antigo.exists());
	}
}
