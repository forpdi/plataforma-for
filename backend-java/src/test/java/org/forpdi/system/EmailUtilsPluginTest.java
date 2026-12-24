package org.forpdi.system;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.apache.commons.mail.HtmlEmail;
import org.apache.commons.mail.SimpleEmail;
import org.junit.After;
import org.junit.Test;

public class EmailUtilsPluginTest {

	@After
	public void limpar() {
		System.clearProperty("smtp.ssl");
		System.clearProperty("smtp.tls");
		System.clearProperty("smtp.host");
	}

	@Test
	public void comTlsExigeConexaoCifradaEConfereOServidor() throws Exception {
		System.setProperty("smtp.tls", "true");
		System.setProperty("smtp.host", "smtp.a.edu.br");
		SimpleEmail email = EmailUtilsPlugin.configure(new SimpleEmail());
		assertEquals("smtp.a.edu.br", email.getHostName());
		assertTrue(email.isStartTLSRequired());
		assertTrue(email.isSSLCheckServerIdentity());
	}

	@Test
	public void semCifraNaoExigeCertificado() throws Exception {
		SimpleEmail email = EmailUtilsPlugin.configure(new SimpleEmail());
		assertFalse(email.isStartTLSRequired());
		assertFalse(email.isSSLOnConnect());
	}

	@Test
	public void assuntoNaoAcrescentaCabecalhos() throws Exception {
		String assunto = "Oi\r\nBcc: outro@x.br\n";
		assertEquals("Oi Bcc: outro@x.br",
				EmailUtilsPlugin.compose(new SimpleEmail(), "a@a.br", "A", assunto, "texto").getSubject());
		assertEquals("Oi Bcc: outro@x.br",
				EmailUtilsPlugin.compose(new HtmlEmail(), "a@a.br", "A", assunto, "texto").getSubject());
	}
}
