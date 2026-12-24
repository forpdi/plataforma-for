package org.forpdi.system;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;


import org.forpdi.core.company.Company;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.planning.fields.attachment.Attachment;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

public class SafeLinkListenerTest {

	@Rule
	public Cenario cenario = new Cenario();

	private Massa massa;

	@Before
	public void preparar() {
		Company a = cenario.instituicao("A");
		cenario.em(cenario.dominio(a, "a.edu.br"));
		User gerente = cenario.membro("gerente@a.edu.br", a, AccessLevels.MANAGER);
		massa = new Massa(cenario, a, gerente);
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
}
