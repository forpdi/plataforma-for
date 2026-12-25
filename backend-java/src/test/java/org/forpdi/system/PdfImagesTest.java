package org.forpdi.system;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicInteger;

import javax.imageio.ImageIO;

import org.forpdi.core.company.Company;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.forrisco.core.item.FieldItem;
import org.forrisco.core.item.Item;
import org.forrisco.core.policy.Policy;
import org.forrisco.core.policy.PolicyController;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.itextpdf.text.pdf.PdfName;
import com.itextpdf.text.pdf.PdfObject;
import com.itextpdf.text.pdf.PdfReader;
import com.itextpdf.text.pdf.PdfStream;
import com.sun.net.httpserver.HttpServer;

public class PdfImagesTest {

	@Rule
	public Cenario cenario = new Cenario();
	@Rule
	public TemporaryFolder pasta = new TemporaryFolder();

	private final AtomicInteger acessos = new AtomicInteger();
	private HttpServer servidor;
	private String endereco;
	private byte[] png;
	private File temporarios;
	private Company a;
	private Massa massa;

	@Before
	public void preparar() throws Exception {
		ByteArrayOutputStream imagem = new ByteArrayOutputStream();
		ImageIO.write(new BufferedImage(7, 5, BufferedImage.TYPE_INT_RGB), "png", imagem);
		png = imagem.toByteArray();
		servidor = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		servidor.createContext("/", troca -> {
			acessos.incrementAndGet();
			troca.sendResponseHeaders(200, png.length);
			troca.getResponseBody().write(png);
			troca.close();
		});
		servidor.start();
		endereco = "http://" + servidor.getAddress().getHostString() + ":" + servidor.getAddress().getPort() + "/x.png";

		temporarios = pasta.newFolder("pdfs");
		System.setProperty("store.pdfs", temporarios.getPath());
		cenario.parametroDeContexto("ARQUIVO_UPLOAD_FORPDI", pasta.newFolder("uploads").getPath());
		cenario.parametroDeContexto("ARQUIVO_DOWNLOAD_FORPDI", "/upload");
		a = cenario.instituicao("A");
		cenario.em(cenario.dominio(a, "a.edu.br"));
		User admin = cenario.membro("admin@a.edu.br", a, AccessLevels.COMPANY_ADMIN);
		massa = new Massa(cenario, a, admin);
		cenario.como(admin);
	}

	@After
	public void encerrar() {
		servidor.stop(0);
		System.clearProperty("store.pdfs");
	}

	private void logotipo(String endereco) {
		Company gravada = cenario.dao().exists(a.getId(), Company.class);
		gravada.setLogo(endereco);
		cenario.dao().persist(gravada);
	}

	private byte[] exportar(String texto) {
		massa.com("FieldItem.isText", true).com("FieldItem.description", texto);
		massa.um(FieldItem.class);
		assertEquals(200, cenario.executar(PolicyController.class, "exportreport", massa.um(Policy.class).getId(),
				"Título \"com\"\r\n aspas", "Autor", false, massa.um(Item.class).getId().toString(), "").status());
		return cenario.arquivoDaResposta();
	}

	/** Quantidade de imagens com as dimensões da imagem de teste. */
	private static int imagens(byte[] pdf) throws IOException {
		PdfReader leitor = new PdfReader(pdf);
		int total = 0;
		for (int i = 0; i < leitor.getXrefSize(); i++) {
			PdfObject objeto = leitor.getPdfObject(i);
			if (objeto != null && objeto.isStream()) {
				PdfStream fluxo = (PdfStream) objeto;
				if (PdfName.IMAGE.equals(fluxo.getAsName(PdfName.SUBTYPE))
						&& fluxo.getAsNumber(PdfName.WIDTH).intValue() == 7) {
					total++;
				}
			}
		}
		return total;
	}

	@Test
	public void naoBuscaImagensNaPropriaMaquina() throws Exception {
		logotipo(endereco);
		File local = pasta.newFile("local.png");
		Files.write(local.toPath(), png);
		byte[] pdf = exportar("<p>texto</p><img src=\"" + endereco + "\"><IMG SRC='" + endereco + "'><img\nsrc=" + endereco
				+ "><img alt=\">\" src=\"" + endereco + "\"><img src=\"" + local.toURI() + "\"><img src=\"" + local.getPath()
				+ "\"/>");
		assertEquals("Requisições feitas pelo servidor", 0, acessos.get());
		assertEquals("Imagens incluídas", 0, imagens(pdf));
	}

	@Test
	public void incluiImagemEmbutidaELogotipoEnviado() throws Exception {
		File uploads = new File(pasta.getRoot(), "uploads");
		Files.write(new File(uploads, "logo.png").toPath(), png);
		logotipo("/upload/logo.png");
		byte[] pdf = exportar("<p>antes</p><img src=\"data:image/png;base64," + Base64.getEncoder().encodeToString(png)
				+ "\" style=\"width: 10px\"><p>depois</p>");
		assertEquals(2, imagens(pdf));
	}

	@Test
	public void soAceitaArquivosDaPropriaInstituicao() throws Exception {
		Files.write(new File(new File(pasta.getRoot(), "uploads"), "logo.png").toPath(), png);
		String base = "https://a.edu.br/";
		cenario.em(cenario.dominio(a, "b.edu.br"));
		PdfImages imagens = cenario.executarBS(PdfImages.class);
		assertNotNull(imagens.load("/upload/logo.png"));
		for (String recusada : new String[] { null, "", "/upload/../logo.png", "/upload/nada.png", base + "logo.png",
				"//a.edu.br/upload/logo.png", "ftp://a.edu.br/x", "data:text/html;base64,AAAA", "data:image/png;base64,AAAA" }) {
			assertNull(String.valueOf(recusada), imagens.load(recusada));
		}
		assertNotNull("O iText buscaria o endereço se recebesse null", imagens.getImage(endereco, null, null, null));
		assertEquals(0, acessos.get());
	}

	@Test
	public void cadaExportacaoSoApagaOsPropriosArquivos() throws Exception {
		File deOutraPessoa = new File(temporarios, "frisco-report-export-1-content.pdf");
		Files.write(deOutraPessoa.toPath(), png);
		exportar("<p>texto</p>");
		cenario.novaRequisicao();
		assertArrayEquals(new String[] { deOutraPessoa.getName() }, temporarios.list());
	}

	@Test
	public void tituloNaoAlteraOsCabecalhos() {
		byte[] pdf = exportar("<p>texto</p>");
		assertTrue(pdf.length > 0);
		assertEquals("inline; filename*=UTF-8''T%C3%ADtulo%20%22com%22%20aspas.pdf",
				cenario.cabecalhoDaResposta("Content-Disposition"));
	}

	/** As versões anteriores mostravam o logotipo e as imagens de outros sites, e quem atualiza não pode perdê-los. */
	@Test
	public void mostraImagensDeOutrosSites() throws Exception {
		logotipo(endereco);
		cenario.fixar(ExternalImages.class, new ExternalImages() {
			@Override
			boolean accepts(java.net.URI address, boolean isLogo) {
				return !address.getPath().equals("/recusada.png");
			}
		});
		byte[] pdf = exportar("<p>texto</p><img src=\"" + endereco + "?a=1&amp;b=2\"><p>depois</p><img src=\"" + endereco + "?a=1&amp;b=2\">"
				+ "<img src=\"" + endereco.replace("x.png", "recusada.png") + "\">");
		assertTrue(imagens(pdf) >= 2);
		assertEquals("Cada endereço é buscado uma vez", 2, acessos.get());
	}

	@Test
	public void imagensDeOutrosSitesNaoChegamARedeInterna() throws Exception {
		String[][] casos = { { "http://200.131.0.1/a.png", "sim", "sim" }, { "https://[2804:14c::1]/a.png", "sim", "sim" }, { "http://192.0.77.2/a.png", "sim", "sim" }, { "http://192.0.0.1/a.png", "não", "não" }, { "http://10.0.0.5/a.png", "não", "sim" },
				{ "http://192.168.0.5:8080/a.png", "não", "sim" }, { "http://[fd00::1]/a.png", "não", "sim" }, { "http://200.131.0.1:22/a.png", "não", "sim" },
				{ "http://127.0.0.1/a.png", "não", "não" }, { "http://localhost/a.png", "não", "não" }, { "http://0.0.0.0/a.png", "não", "não" },
				{ "http://169.254.169.254/a.png", "não", "não" }, { "http://100.64.0.1/a.png", "não", "não" }, { "http://[::1]/a.png", "não", "não" },
				{ "http://[::ffff:127.0.0.1]/a.png", "não", "não" }, { "http://[64:ff9b::a00:1]/a.png", "não", "não" }, { "http://[2002:a00:1::]/a.png", "não", "não" },
				{ "http://ana@200.131.0.1/a.png", "não", "não" }, { "ftp://200.131.0.1/a.png", "não", "não" }, { "file:///etc/passwd", "não", "não" } };
		for (String[] caso : casos) {
			for (int i = 1; i <= 2; i++) {
				assertEquals(caso[0] + (i == 2 ? " no logotipo" : " no texto"), "sim".equals(caso[i]),
						new ExternalImages().accepts(new java.net.URI(caso[0]), i == 2));
			}
		}
	}

	/** Um endereço aceito não pode levar a outro que não seria. */
	@Test
	public void redirecionamentosSaoConferidos() throws Exception {
		servidor.createContext("/redireciona", troca -> {
			troca.getResponseHeaders().add("Location", "/recusada.png");
			troca.sendResponseHeaders(302, -1);
			troca.close();
		});
		ExternalImages imagens = new ExternalImages() {
			@Override
			boolean accepts(java.net.URI address, boolean isLogo) {
				return !address.getPath().equals("/recusada.png");
			}
		};
		assertNull(imagens.fetch(endereco.replace("x.png", "redireciona"), false));
		assertEquals(0, acessos.get());
		assertArrayEquals(png, imagens.fetch(endereco, false));
	}

	private static ExternalImages semRestricaoDeEndereco(java.time.Duration prazo) {
		return new ExternalImages(prazo) {
			@Override
			boolean accepts(java.net.URI address, boolean isLogo) {
				return true;
			}
		};
	}

	/** Cada byte renovava o limite da leitura, nos cabeçalhos, no corpo ou no tamanho de um bloco. */
	@Test(timeout = 30000)
	public void umaRespostaAosPoucosNaoPrendeAExportacao() throws Exception {
		for (String inicio : new String[] { "HTTP/1.1 200 OK\r\nX: ", "HTTP/1.1 200 OK\r\nContent-Length: 500\r\n\r\n",
				"HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n5;" }) {
			conferirPrazo(inicio);
		}
	}

	@Test(timeout = 30000)
	public void umSiteQueNaoRespondeNaoGastaOPrazoDosOutros() throws Exception {
		try (java.net.ServerSocket mudo = new java.net.ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
			ExternalImages imagens = semRestricaoDeEndereco(java.time.Duration.ofSeconds(10));
			assertNull(imagens.fetch("http://" + mudo.getInetAddress().getHostAddress() + ":" + mudo.getLocalPort() + "/a.png", false));
			assertNotNull(imagens.fetch(endereco, false));
		}
		servidor.createContext("/parada", troca -> {
			troca.sendResponseHeaders(200, 500);
			troca.getResponseBody().flush();
		});
		ExternalImages imagens = semRestricaoDeEndereco(java.time.Duration.ofSeconds(6));
		assertNull("Começou a responder e parou", imagens.fetch(endereco.replace("x.png", "parada"), false));
		assertNotNull(imagens.fetch(endereco, false));
	}

	@Test(timeout = 30000)
	public void umaImagemQueDemoraAChegarPodeUsarORestoDoPrazo() throws Exception {
		servidor.createContext("/lenta", troca -> {
			troca.sendResponseHeaders(200, 2);
			troca.getResponseBody().write(1);
			troca.getResponseBody().flush();
			try {
				Thread.sleep(3000);
			} catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
			}
			troca.getResponseBody().write(2);
			troca.close();
		});
		assertArrayEquals(new byte[] { 1, 2 }, semRestricaoDeEndereco(java.time.Duration.ofSeconds(10)).fetch(endereco.replace("x.png", "lenta"), false));
	}

	private static void conferirPrazo(String comeco) throws Exception {
		try (java.net.ServerSocket lento = new java.net.ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
			Thread servidorLento = new Thread(() -> {
				try (java.net.Socket conexao = lento.accept()) {
					for (int i = 0; i < 200; i++) {
						conexao.getOutputStream().write(i == 0 ? comeco.getBytes() : "a".getBytes());
						conexao.getOutputStream().flush();
						Thread.sleep(200);
					}
				} catch (IOException | InterruptedException ex) {
					return; // a conexão foi fechada no prazo
				}
			});
			servidorLento.setDaemon(true);
			servidorLento.start();
			long inicio = System.nanoTime();
			assertNull(semRestricaoDeEndereco(java.time.Duration.ofSeconds(2)).fetch("http://" + lento.getInetAddress().getHostAddress() + ":"
					+ lento.getLocalPort() + "/a.png", false));
			long segundos = (System.nanoTime() - inicio) / 1_000_000_000;
			assertTrue(segundos + " s", segundos < 6);
		}
	}

	@Test
	public void aQuantidadeEOTamanhoDasImagensTemLimite() throws Exception {
		servidor.createContext("/grande", troca -> {
			acessos.incrementAndGet();
			int tamanho = Integer.parseInt(troca.getRequestURI().getQuery().split("-")[0]) * 1024 * 1024;
			troca.sendResponseHeaders(200, tamanho);
			try {
				troca.getResponseBody().write(new byte[tamanho]);
			} catch (IOException ex) {
				return; // quem pediu desistiu no limite
			} finally {
				troca.close();
			}
		});
		String grande = endereco.replace("x.png", "grande?");
		ExternalImages imagens = semRestricaoDeEndereco(java.time.Duration.ofSeconds(30));
		assertNull("Maior que 5 MB", imagens.fetch(grande + "6", false));
		imagens = semRestricaoDeEndereco(java.time.Duration.ofSeconds(30));
		for (int i = 1; i <= 6; i++) {
			assertEquals("Imagem " + i + " de 4 MB, com 20 no total", i <= 5, imagens.fetch(grande + "4-" + i, false) != null);
		}
		imagens = semRestricaoDeEndereco(java.time.Duration.ofSeconds(30));
		acessos.set(0);
		for (int i = 0; i < 40; i++) {
			imagens.fetch(endereco + "?" + i, false);
		}
		assertEquals(30, acessos.get());
	}
}
