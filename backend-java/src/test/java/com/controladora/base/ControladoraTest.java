package com.controladora.base;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;

import org.forpdi.core.user.UserController;
import org.forpdi.testes.Cenario;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.mockito.Mockito;

public class ControladoraTest {

	@Rule
	public TemporaryFolder pasta = new TemporaryFolder();
	@Rule
	public Cenario cenario = new Cenario();

	private File uploads;
	private Controladora controladora;

	@Before
	public void preparar() {
		this.uploads = new File(pasta.getRoot(), "uploads");
		ServletContext contexto = Mockito.mock(ServletContext.class);
		Mockito.when(contexto.getInitParameter(Controladora.URL_UPLOAD_FILE)).thenReturn(uploads.getPath());
		Mockito.when(contexto.getInitParameter(Controladora.URL_DOWNLOAD_FILE)).thenReturn("/upload");
		this.controladora = new Controladora(contexto);
	}

	private static HttpServletRequest multipart(String arquivo, String conteudo, String nome, String chave)
			throws Exception {
		String corpo = "--x\r\nContent-Disposition: form-data; name=\"nome\"\r\n\r\n" + nome
				+ "\r\n--x\r\nContent-Disposition: form-data; name=\"chave\"\r\n\r\n" + chave
				+ "\r\n--x\r\nContent-Disposition: form-data; name=\"file\"; filename=\"" + arquivo
				+ "\"\r\nContent-Type: application/octet-stream\r\n\r\n" + conteudo + "\r\n--x--\r\n";
		final ByteArrayInputStream bytes = new ByteArrayInputStream(corpo.getBytes(StandardCharsets.ISO_8859_1));
		HttpServletRequest request = Mockito.mock(HttpServletRequest.class);
		Mockito.when(request.getMethod()).thenReturn("POST");
		Mockito.when(request.getContentType()).thenReturn("multipart/form-data; boundary=x");
		Mockito.when(request.getInputStream()).thenReturn(new ServletInputStream() {
			@Override
			public int read() {
				return bytes.read();
			}

			@Override
			public boolean isFinished() {
				return bytes.available() == 0;
			}

			@Override
			public boolean isReady() {
				return true;
			}

			@Override
			public void setReadListener(ReadListener listener) {
			}
		});
		return request;
	}

	@Test
	public void ignoraOsCamposQueFormavamOCaminhoDoArquivo() throws Exception {
		String url = controladora.enviaArquivo(
				multipart("a.png", (char) 0x89 + "PNG....", "../../deployments/invasor", "/../../x"));
		assertTrue(url, url.matches("/upload/[0-9a-f-]{36}[.]png"));
		assertArrayEquals(new String[] { "uploads" }, pasta.getRoot().list());
		assertEquals(1, uploads.list().length);
	}

	@Test(expected = IllegalArgumentException.class)
	public void recusaPacoteDeAplicacao() throws Exception {
		controladora.enviaArquivo(multipart("invasor.war", "PK..", "x", "y"));
	}

	@Test
	public void pastaPublicaSoRecebeImagens() throws Exception {
		try {
			controladora.enviaArquivo(multipart("ata.pdf", "%PDF-1.4", "x", "y"));
			fail("Aceitou um documento");
		} catch (IllegalArgumentException ex) {
			assertEquals("Envie uma imagem.", ex.getMessage());
		}
	}

	@Test
	public void uploadExigeLogin() {
		assertEquals(401, cenario.anonimo().executar(UserController.class, "uploadFile").status());
	}
}
