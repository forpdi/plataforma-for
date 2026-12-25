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
		System.setProperty("smtp.ssl", "false");
		System.setProperty("smtp.host", "smtp.a.edu.br");
		SimpleEmail email = EmailUtilsPlugin.configure(new SimpleEmail());
		assertEquals("smtp.a.edu.br", email.getHostName());
		assertTrue(email.isStartTLSRequired());
		assertTrue(email.isSSLCheckServerIdentity());
	}

	/** As versões anteriores não conferiam, e um servidor da própria rede costuma ter certificado com outro nome. */
	@Test
	public void naPropriaRedeOServidorNaoEhConferido() throws Exception {
		System.setProperty("smtp.tls", "true");
		for (String[] caso : new String[][] { { "localhost", "true" }, { "192.168.0.5", "true" }, { "8.8.8.8", "false" } }) {
			System.setProperty("smtp.host", caso[0]);
			SimpleEmail email = EmailUtilsPlugin.configure(new SimpleEmail());
			assertEquals(caso[0], Boolean.valueOf(caso[1]), !email.isSSLCheckServerIdentity() && !email.isStartTLSRequired());
			assertTrue(email.isStartTLSEnabled());
		}
	}

	@Test
	public void semCifraNaoExigeCertificado() throws Exception {
		System.setProperty("smtp.tls", "false");
		System.setProperty("smtp.ssl", "false");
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
