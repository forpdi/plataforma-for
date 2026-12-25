package org.forpdi.system;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.apache.commons.mail.EmailException;
import org.apache.commons.mail.HtmlEmail;
import org.apache.commons.mail.SimpleEmail;
import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class EmailUtilsPluginTest {

	@Rule
	public TemporaryFolder pasta = new TemporaryFolder();

	@After
	public void limpar() {
		System.clearProperty("smtp.ssl");
		System.clearProperty("smtp.tls");
		System.clearProperty("smtp.host");
		System.clearProperty("smtp.user");
		System.clearProperty("smtp.password");
		System.clearProperty("smtp.port");
		System.clearProperty("store.files");
		EmailUtilsPlugin.forget();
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

	/** O docker-compose.yml deixa o usuário em branco, e a conta de exemplo do WAR faria o servidor recusar o envio. */
	@Test
	public void aContaDeExemploNaoEhUsada() throws Exception {
		String[][] casos = { { "forpdi", "forpdiforpdiforpdi", "false" }, { "forpdi", "senha-de-verdade", "true" } };
		for (String[] caso : casos) {
			System.setProperty("smtp.host", "smtp.a.edu.br");
			System.setProperty("smtp.user", caso[0]);
			System.setProperty("smtp.password", caso[1]);
			SimpleEmail email = EmailUtilsPlugin.configure(new SimpleEmail());
			email.setFrom("a@a.br").addTo("b@b.br").setMsg("texto").buildMimeMessage();
			assertEquals(caso[1], caso[2], String.valueOf(email.getMailSession().getProperty("mail.smtp.auth")).replace("null", "false"));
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

	/** Um servidor da própria rede. Anota se cada tentativa exigia a conexão cifrada. */
	private String enviar(boolean ofereceCifra, List<Boolean> tentativas) throws EmailException {
		System.setProperty("smtp.tls", "true");
		System.setProperty("smtp.host", "127.0.0.1");
		return EmailUtilsPlugin.send(() -> EmailUtilsPlugin.compose(new SimpleEmail() {
			@Override
			public String send() throws EmailException {
				tentativas.add(this.isStartTLSRequired());
				if (this.isStartTLSRequired() && !ofereceCifra) {
					throw new EmailException(new IOException("STARTTLS is required but host does not support STARTTLS"));
				}
				return "enviado";
			}
		}, "a@a.br", "A", "assunto", "texto"));
	}

	@Test
	public void quemNuncaOfereceuConexaoCifradaContinuaRecebendo() throws Exception {
		List<Boolean> tentativas = new ArrayList<>();
		assertEquals("enviado", enviar(false, tentativas));
		assertEquals(Arrays.asList(true, false), tentativas);
	}

	@Test
	public void quemJaUsouConexaoCifradaNaoRecebeSemEla() throws Exception {
		System.setProperty("store.files", pasta.getRoot().getPath() + "/files");
		List<Boolean> tentativas = new ArrayList<>();
		assertEquals("enviado", enviar(true, tentativas));
		enviar(true, tentativas);
		EmailUtilsPlugin.forget(); // reiniciou
		try {
			enviar(false, tentativas);
			fail("Enviou sem cifra");
		} catch (EmailException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("nada foi enviado"));
		}
		assertEquals(Arrays.asList(true, true, true), tentativas);
		assertEquals("Anotado uma vez", 1, Files.readAllLines(pasta.getRoot().toPath().resolve("files/.smtp-cifrado")).size());
	}

	/** A lista é uma pasta: não dá para ler nem gravar. */
	@Test
	public void semAListaDosServidoresOErroDizACausa() throws Exception {
		System.setProperty("store.files", pasta.getRoot().getPath());
		Files.createDirectory(pasta.getRoot().toPath().resolve(".smtp-cifrado"));
		List<Boolean> tentativas = new ArrayList<>();
		assertEquals("O que já foi enviado não vira erro", "enviado", enviar(true, tentativas));
		EmailUtilsPlugin.forget();
		EmailException erro = assertThrows(EmailException.class, () -> enviar(false, tentativas));
		assertTrue(erro.getMessage(), erro.getMessage().startsWith("Não foi possível ler "));
		assertEquals(Arrays.asList(true, true), tentativas);

		Files.delete(pasta.getRoot().toPath().resolve(".smtp-cifrado"));
		enviar(true, tentativas);
		Files.delete(pasta.getRoot().toPath().resolve(".smtp-cifrado"));
		enviar(true, tentativas);
		assertTrue("O próximo envio anota de novo", Files.exists(pasta.getRoot().toPath().resolve(".smtp-cifrado")));
	}

	/** A mensagem de erro vem da biblioteca: se ela mudar, o servidor sem cifra deixaria de receber. */
	@Test(timeout = 20000)
	public void umServidorDeVerdadeSemConexaoCifradaRecebe() throws Exception {
		List<String> recebido = Collections.synchronizedList(new ArrayList<>());
		try (ServerSocket servidor = new ServerSocket(0, 5, InetAddress.getLoopbackAddress())) {
			Thread atendente = new Thread(() -> atender(servidor, recebido));
			atendente.setDaemon(true);
			atendente.start();
			System.setProperty("smtp.tls", "true");
			System.setProperty("smtp.host", "127.0.0.1");
			System.setProperty("smtp.port", String.valueOf(servidor.getLocalPort()));
			EmailUtilsPlugin.sendSimpleEmail("b@b.br", "B", "assunto", "texto do aviso");
		}
		assertTrue(recebido.toString(), recebido.contains("texto do aviso"));
	}

	private static void atender(ServerSocket servidor, List<String> recebido) {
		while (!servidor.isClosed()) {
			try (Socket conexao = servidor.accept();
					BufferedReader entrada = new BufferedReader(new InputStreamReader(conexao.getInputStream(), StandardCharsets.UTF_8))) {
				OutputStream saida = conexao.getOutputStream();
				saida.write("220 teste\r\n".getBytes(StandardCharsets.UTF_8));
				boolean corpo = false;
				for (String linha = entrada.readLine(); linha != null; linha = entrada.readLine()) {
					recebido.add(linha);
					if (corpo && !".".equals(linha)) {
						continue;
					}
					corpo = "DATA".equals(linha);
					saida.write((corpo ? "354 ok\r\n" : "250 ok\r\n").getBytes(StandardCharsets.UTF_8));
				}
			} catch (IOException ex) {
				recebido.add("conexão encerrada");
			}
		}
	}
}
