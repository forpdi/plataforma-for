package org.forpdi.system.factory;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringEscapeUtils;
import org.forpdi.core.company.Company;
import org.forpdi.core.company.CompanyMessage;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.planning.attribute.AttributeInstance;
import org.forpdi.planning.document.DocumentAttribute;
import org.forpdi.system.FileStorage;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.forrisco.core.item.FieldItem;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.mockito.Mockito;

public class LegacyPicturesTest {

	private static final String FOTO = "/upload/imageicon-[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}";

	@Rule
	public Cenario cenario = new Cenario();
	@Rule
	public TemporaryFolder pasta = new TemporaryFolder();

	private File publica;
	private File privada;
	private Company a;
	private Company b;
	private User ana;
	private User bia;

	@Before
	public void preparar() throws IOException {
		publica = pasta.newFolder("publica");
		privada = new File(pasta.getRoot(), "privada"); // na primeira vez, ainda não existe
		a = cenario.instituicao("A");
		b = cenario.instituicao("B");
		cenario.dominio(a, "a.edu.br:8081");
		ana = cenario.membro("ana@a.edu.br", a, AccessLevels.MANAGER);
		bia = cenario.membro("bia@b.edu.br", b, AccessLevels.MANAGER);
	}

	private int renomear(FileStorage publicados) throws IOException {
		cenario.novaRequisicao();
		int restantes = new LegacyPictures(cenario.dao(), publicados, new FileStorage(privada.getPath())).rename();
		cenario.novaRequisicao();
		return restantes;
	}

	private int renomear() throws IOException {
		return renomear(new FileStorage(publica.getPath()));
	}

	/** O conteúdo é o próprio nome, para saber depois qual imagem aparece. */
	private void arquivos(String... nomes) throws IOException {
		for (String nome : nomes) {
			Files.writeString(publica.toPath().resolve(nome), nome);
		}
	}

	private void foto(User pessoa, String endereco) {
		User atual = cenario.dao().exists(pessoa.getId(), User.class);
		atual.setPicture(endereco);
		cenario.salvar(atual);
	}

	private String foto(User pessoa) {
		cenario.novaRequisicao();
		return cenario.dao().exists(pessoa.getId(), User.class).getPicture();
	}

	private FieldItem item(String texto) {
		return new Massa(cenario, a, ana).com("FieldItem.description", texto).um(FieldItem.class);
	}

	private String texto(FieldItem item) {
		cenario.novaRequisicao();
		return cenario.dao().exists(item.getId(), FieldItem.class).getDescription();
	}

	/** O que aparece no lugar de cada imagem: o conteúdo do arquivo ou "quebrada". */
	private List<String> imagens(String texto) throws IOException {
		List<String> imagens = new ArrayList<>();
		Matcher imagem = Pattern.compile("/upload/([^\"]+)").matcher(texto);
		while (imagem.find()) {
			Path arquivo = publica.toPath().resolve(imagem.group(1).replace("&amp;", "&"));
			imagens.add(Files.exists(arquivo) ? Files.readString(arquivo) : "quebrada");
		}
		return imagens;
	}

	@Test
	public void asFotosGanhamUmNomeAleatorio() throws Exception {
		User eva = cenario.membro("eva@a.edu.br", a, AccessLevels.COLABORATOR);
		User leo = cenario.membro("leo@a.edu.br", a, AccessLevels.COLABORATOR);
		arquivos("imageicon-5", "imageicon-55", "imageicon-undefined", "3f2a.png");
		foto(ana, "https://a.edu.br/forpdi/upload/imageicon-5");
		foto(eva, "/upload/imageicon-undefined");
		foto(leo, "/upload/imageicon-undefined");
		foto(bia, "/upload/3f2a.png");
		assertEquals(0, renomear());

		String nova = foto(ana);
		assertTrue(nova, nova.matches("https://a\\.edu\\.br/forpdi" + FOTO));
		assertEquals(Arrays.asList("imageicon-5"), imagens(nova));
		assertEquals("Quem dividia o arquivo continua dividindo", foto(eva), foto(leo));
		assertEquals("/upload/3f2a.png", foto(bia));
		assertEquals("Nem a que ninguém usa se perde", 4, publica.list().length);
		assertFalse(new TreeSet<>(Arrays.asList(publica.list())).removeAll(Arrays.asList("imageicon-5", "imageicon-55", "imageicon-undefined")));
		assertEquals(0, renomear());
		assertEquals("Só muda uma vez", nova, foto(ana));
	}

	@Test
	public void asImagensDosTextosGanhamUmNomeAleatorio() throws Exception {
		arquivos("-.png", "-.tif", "-.foto 1.JPG", "-.ação & cia, v2.gif", "-.pdf");
		FieldItem item = item("<img src=\"/upload/-.png\"><img src=\"/upload/-.ação &amp; cia, v2.gif\">");
		DocumentAttribute documento = new Massa(cenario, b, bia).com("DocumentAttribute.value", "<p>$1 x</p><img src=\"/upload/-.png\"><img src=\"/upload/-.tif\">")
				.um(DocumentAttribute.class);
		AttributeInstance valor = new Massa(cenario, a, ana).com("AttributeInstance.value", "<img src=\"/upload/-.foto 1.JPG\">")
				.um(AttributeInstance.class);
		assertEquals(0, renomear());

		assertEquals(Arrays.asList("-.png", "-.ação & cia, v2.gif"), imagens(texto(item)));
		String doDocumento = cenario.dao().exists(documento.getId(), DocumentAttribute.class).getValue();
		assertTrue(doDocumento, doDocumento.startsWith("<p>$1 x</p><img src=\"/upload/"));
		assertEquals(Arrays.asList("-.png", "-.tif"), imagens(doDocumento));
		assertEquals(Arrays.asList("-.foto 1.JPG"), imagens(cenario.dao().exists(valor.getId(), AttributeInstance.class).getValue()));
		assertEquals("Só fica o que não é imagem, que o Apache não publica", 1,
				Arrays.stream(publica.list()).filter(nome -> nome.startsWith("-")).count());
	}

	/** Copiar e colar uma imagem no editor grava o endereço inteiro e codificado. */
	@Test
	public void asOutrasFormasDoEnderecoTambemSaoAchadas() throws Exception {
		arquivos("-.0 logo ação.png", "-.a\u00a0b.png", "-.22.jpg", "-.22.jpg-de perfil.jpg", "-.100%.gif");
		String antes = "<img src=\"http://a.edu.br:80/upload/-.0%20logo%20a%c3%a7%C3%A3o.png\"><img src=\"/upload/-.a&nbsp;b.png\">"
				+ "<img src=\"/upload/-.22.jpg-de perfil.jpg\"><img src=\"/upload/-.22.jpg?v=1\"><img src=\"/upload/-.100%.gif\">";
		FieldItem item = item(antes);
		assertEquals(0, renomear());
		String depois = texto(item);
		assertFalse(depois, depois.contains("/upload/-"));
		assertTrue(depois, depois.startsWith("<img src=\"http://a.edu.br:80/upload/"));
		assertEquals(Arrays.asList("-.0 logo ação.png", "-.a\u00a0b.png", "-.22.jpg-de perfil.jpg", "-.22.jpg", "-.100%.gif"),
				imagens(depois.replace("?v=1", "")));
	}

	/** Nenhum original é apagado enquanto algum texto ainda puder citá-lo, por mais estranho que seja o endereço. */
	@Test
	public void nenhumaCitacaoDesconhecidaEscapa() throws Exception {
		String[] estranhos = { "/upload\\/-.png", "/upload\\%2D.png", "/upload/%2D.png", "/upload/&#45;.png", "&#x2F;upload&#x2F;-.png", "/upload/%252D.png",
				"/upload/./-.png", "/upload/x/y/../../-.png", "http://outro.edu.br/upload/-.png", "/upload/-.png%", "/upload/-.xyz /upload/-.png|" };
		for (String estranho : estranhos) {
			FieldItem item = item("<p>50% de /upload/-.semarquivo e " + estranho + "</p>");
			arquivos("-.png");
			assertEquals(estranho, 1, renomear());
			assertTrue(estranho, new File(publica, "-.png").exists());
			assertTrue(estranho, texto(item).endsWith(estranho + "</p>"));
			cenario.dao().execute(sessao -> sessao.createQuery("delete from " + FieldItem.class.getName()).executeUpdate());
		}
		assertEquals("Sem citação, pode ser apagado", 0, renomear());
	}

	/** O que um navegador mostraria antes e depois, com cada nome escrito de cada jeito. */
	@Test
	public void oNavegadorMostraAsMesmasImagensAntesEDepois() throws Exception {
		String[] nomes = { "-.png", "-.tif", "-.tiff", "-.jpg", "-.jpg.png", "-.22.jpg", "-.22.jpg-de perfil.jpg", "-.22.jpg de perfil.jpg", "-.a (1).png",
				"-.a (1).png) b.gif", "-.ação & 'cia', v2+1.png", "-.100%.gif", "-.%41.gif", "-.a\u00a0b.webp", "-.x;y=z.svg", "-.日本.png", "imageicon-5",
				"imageicon-55", "imageicon-undefined" };
		arquivos(nomes);
		List<FieldItem> itens = new ArrayList<>();
		List<String> antes = new ArrayList<>();
		for (String nome : nomes) {
			String escapado = StringEscapeUtils.escapeHtml4(nome);
			String codificado = new URI(null, null, "/" + nome, null).toASCIIString().substring(1).replace("&", "&amp;");
			String decimais = nome.replace("%", "%25").chars().mapToObj(letra -> "&#" + letra + ";").collect(Collectors.joining());
			String hexadecimais = nome.replace("%", "%25").chars().mapToObj(letra -> "&#x" + Integer.toHexString(letra) + ";").collect(Collectors.joining());
			for (String forma : new String[] { nome.matches(".*%4.*|.*[&].*") ? codificado : escapado, codificado, codificado.toLowerCase().equals(codificado)
					? codificado : codificado.replaceAll("%C3", "%c3"), decimais, hexadecimais, codificado.replace("-", "%2D") }) {
				for (String pasta : new String[] { "/upload/", "/upload//", "http://a.edu.br/upload/", "https://A.edu.br:8081/forpdi/upload/", "//a.edu.br/upload/",
						"http://10.0.0.1/upload/", "/./upload/./" }) {
					String texto = "<p>50% /upload/ e -.png</p><img alt=\"x\" src=\"" + pasta + forma + "\"><img src='" + pasta + codificado.replace("'", "%27") + "?v=1'>";
					itens.add(item(texto));
					antes.add(noNavegador(texto));
				}
			}
		}
		renomear();
		int mudaram = 0;
		for (int i = 0; i < itens.size(); i++) {
			String depois = texto(itens.get(i));
			assertEquals(depois, antes.get(i), noNavegador(depois));
			assertFalse(depois, noNavegador(depois).contains("quebrada"));
			mudaram += depois.matches(".*[0-9a-f]{8}-[0-9a-f]{4}-.*") ? 1 : 0;
		}
		assertTrue(mudaram + " de " + itens.size(), mudaram > itens.size() / 2);
	}

	private String noNavegador(String texto) throws IOException {
		List<String> imagens = new ArrayList<>();
		Matcher imagem = Pattern.compile("src=(?:\"([^\"]*)\"|'([^']*)')").matcher(texto);
		while (imagem.find()) {
			String endereco = StringEscapeUtils.unescapeHtml4(imagem.group(1) == null ? imagem.group(2) : imagem.group(1)).split("[?#]")[0];
			StringBuilder nome = new StringBuilder();
			Matcher parte = Pattern.compile("(?:%[0-9a-fA-F]{2})+|.", Pattern.DOTALL).matcher(endereco.substring(endereco.lastIndexOf('/') + 1));
			while (parte.find()) {
				nome.append(parte.group().length() > 1 ? URLDecoder.decode(parte.group(), StandardCharsets.UTF_8) : parte.group());
			}
			Path arquivo = publica.toPath().resolve(nome.toString());
			imagens.add(Files.exists(arquivo) ? Files.readString(arquivo) : "quebrada: " + nome);
		}
		return imagens.toString();
	}

	@Test
	public void osParentesesEscapadosDoMarkdownSaoAchados() throws Exception {
		arquivos("-.a (1).png", "-.d'agua.png");
		item("![a](/upload/-.a%20\\(1\\).png)");
		item("<img src=\"/upload/-.d&apos;agua.png\">");
		assertEquals(2, renomear());
		assertTrue(new File(publica, "-.a (1).png").exists());
		assertTrue(new File(publica, "-.d'agua.png").exists());
	}

	/** Nem os parênteses nem os espaços podem esconder de quem é o endereço. */
	@Test
	public void aImagemDeOutroServidorNaoMuda() throws Exception {
		arquivos("-.png");
		String texto = "<img src=\"http://outro.edu.br/a (b);c/upload/-.png\"> http://outro.edu.br/upload/-.png";
		FieldItem item = item(texto);
		assertEquals(1, renomear());
		assertEquals(texto, texto(item));
	}

	@Test
	public void oEnderecoDigitadoEmUmaFraseMuda() throws Exception {
		arquivos("-.png", "-.gif", "-.jpg");
		FieldItem item = item("<p>Veja /upload/-.png, /upload/-.gif&nbsp;ou “/upload/-.jpg”... [/upload/-.png]</p>");
		assertEquals(0, renomear());
		assertTrue(texto(item), texto(item).matches("<p>Veja /upload/[0-9a-f-]{36}\\.png, /upload/[0-9a-f-]{36}\\.gif&nbsp;ou “/upload/[0-9a-f-]{36}\\.jpg”\\.\\.\\. \\[/upload/[0-9a-f-]{36}\\.png\\]</p>"));
	}

	@Test
	public void variasCitacoesSemAspasMudam() throws Exception {
		arquivos("-.png", "-.gif", "imageicon-5", "imageicon-6");
		FieldItem item = item("![a](/upload/-.png) e ![b](/upload/-.gif \"b\")\n/upload//imageicon-5 /upload/imageicon-6");
		assertEquals(0, renomear());
		String depois = texto(item);
		assertFalse(depois, depois.contains("/-.") || depois.contains("imageicon-5 ") || depois.endsWith("imageicon-6"));
		assertEquals(4, publica.list().length);
	}

	/** O servidor antigo sem UTF-8 trocava cada acento por "?" no disco, e a imagem não abria. */
	@Test
	public void aImagemComAcentoTrocadoNoDiscoVoltaAAparecer() throws Exception {
		arquivos("-.a??o.png", "-.pé.png");
		Files.writeString(Path.of(URI.create(publica.toURI() + "-.p%E9.png")), "outra codificação");
		FieldItem item = item("<img src=\"/upload/-.ação.png\"><img src=\"/upload/-.a%C3%A7&atilde;o.png\"><img src=\"/upload/-.pé.png\">");
		assertEquals(0, renomear());
		assertEquals(Arrays.asList("-.a??o.png", "-.a??o.png", "-.pé.png"), imagens(texto(item)));
	}

	/** As mensagens de uma instituição têm dois campos no id, e as outras tabelas são lidas em partes. */
	@Test
	public void todosOsRegistrosMudam() throws Exception {
		arquivos("-.png");
		CompanyMessage mensagem = new CompanyMessage();
		mensagem.setCompany(a);
		mensagem.setMessageKey("aviso");
		mensagem.setMessageValue("<img src=\"/upload/-.png\">");
		cenario.salvar(mensagem);
		List<FieldItem> itens = new ArrayList<>();
		for (int i = 0; i < 201; i++) {
			itens.add(item("<img src=\"/upload/-.png\">"));
		}
		assertEquals(0, renomear());
		for (FieldItem item : itens) {
			assertFalse(texto(item).contains("-.png"));
		}
		List<String> valor = new ArrayList<>();
		cenario.dao().execute(sessao -> valor.add((String) sessao.createQuery("select messageValue from " + CompanyMessage.class.getName()).uniqueResult()));
		assertEquals(Arrays.asList("-.png"), imagens(valor.get(0)));
	}

	@Test
	public void aNotaSemArquivoNaoTrocaOTexto() throws Exception {
		Files.createDirectories(privada.toPath());
		Files.writeString(privada.toPath().resolve(LegacyPictures.HISTORY), "\n-.png\t0f8fad5b-d9cb-469f-a165-70867728950e.png");
		FieldItem item = item("<img src=\"/upload/-.png\">");
		assertEquals(0, renomear());
		assertEquals("<img src=\"/upload/-.png\">", texto(item));
	}

	/** Nenhum original é apagado enquanto algum texto ainda puder citá-lo. */
	@Test
	public void aImagemCitadaDeUmJeitoDesconhecidoContinuaNoLugar() throws Exception {
		arquivos("-.png", "-.a b.png", "-.gif");
		String estranho = "<img src=\"http://b.edu.br/upload/-.png\"><img src=\"/upload/-.a%20&#x62;.png\">";
		FieldItem item = item(estranho);
		FieldItem outro = item("<img src=\"/upload/-.gif\">");
		assertEquals(2, renomear());
		assertEquals(2, renomear());
		assertEquals(estranho, texto(item));
		assertTrue(new File(publica, "-.png").exists());
		assertTrue(new File(publica, "-.a b.png").exists());
		assertFalse(texto(outro), texto(outro).contains("-.gif"));
		assertEquals("Cada reinício não pode deixar mais uma cópia", 5, publica.list().length);
	}

	/** O Apache só publica as extensões conhecidas, e a versão antiga aceitava qualquer uma. */
	@Test
	public void asImagensComOutraExtensaoVoltamAAparecer() throws Exception {
		Files.write(publica.toPath().resolve("-.jfif"), new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16 });
		Files.write(publica.toPath().resolve("-"), new byte[] { (byte) 0x89, 'P', 'N', 'G', 13, 10 });
		arquivos("-.exe");
		FieldItem item = item("<img src=\"/upload/-.jfif\"><img src=\"/upload/-\">");
		assertEquals(0, renomear());
		assertTrue(texto(item), texto(item).matches("<img src=\"/upload/[0-9a-f-]{36}\\.jpg\"><img src=\"/upload/[0-9a-f-]{36}\\.png\">"));
		assertTrue(new File(publica, "-.exe").exists());
	}

	@Test
	public void umNomeParecidoNaoEhConfundido() throws Exception {
		arquivos("-.tif");
		String antes = "<img src=\"/upload/-.tiff\"><img src=\"/upload/-.tif.png\">";
		FieldItem item = item(antes);
		assertEquals(0, renomear());
		assertEquals("As imagens que não estão na pasta não mudam", antes, texto(item));
	}

	/** O texto que não tem espaço para o nome novo não pode prender os demais nem perder a imagem. */
	@Test
	public void umRegistroQueNaoPodeMudarNaoPrendeOsOutros() throws Exception {
		String imagem = "<img src=\"/upload/-.png\">";
		AttributeInstance cheio = new Massa(cenario, a, ana).com("AttributeInstance.value", "x".repeat(4000 - imagem.length()) + imagem)
				.um(AttributeInstance.class);
		AttributeInstance outro = new Massa(cenario, a, ana).com("AttributeInstance.value", imagem).um(AttributeInstance.class);
		arquivos("-.png", "imageicon-5", "imageicon-50");
		foto(ana, "/" + "x".repeat(255 - "//upload/imageicon-50".length()) + "/upload/imageicon-50");
		foto(bia, "/upload/imageicon-5");
		assertEquals(2, renomear());
		assertEquals(2, renomear());

		assertEquals(Arrays.asList("-.png"), imagens(cenario.dao().exists(cheio.getId(), AttributeInstance.class).getValue()));
		String mudado = cenario.dao().exists(outro.getId(), AttributeInstance.class).getValue();
		assertFalse(mudado, mudado.contains("-.png"));
		assertEquals(Arrays.asList("-.png"), imagens(mudado));
		assertEquals(Arrays.asList("imageicon-50"), imagens(foto(ana)));
		assertTrue(foto(bia), foto(bia).matches(FOTO));
		assertEquals("Cada reinício não pode deixar mais uma cópia", 5, publica.list().length);
	}

	@Test
	public void semPermissaoAsImagensContinuamAparecendo() throws Exception {
		arquivos("imageicon-5");
		foto(ana, "/upload/imageicon-5");
		FileStorage soLeitura = Mockito.spy(new FileStorage(publica.getPath()));
		Mockito.doReturn(false).when(soLeitura).canDelete();
		assertEquals(1, renomear(soLeitura));
		assertEquals("/upload/imageicon-5", foto(ana));
		assertEquals(1, publica.list().length);
	}

	@Test
	public void aInterrupcaoEmQualquerPassoNaoPerdeAImagem() throws Exception {
		arquivos("imageicon-5", "imageicon-6");
		foto(ana, "/upload/imageicon-5");
		foto(bia, "/upload/imageicon-6");
		FileStorage semEspaco = Mockito.spy(new FileStorage(publica.getPath()));
		Mockito.doThrow(new IOException("sem espaço")).when(semEspaco).copyAs(Mockito.eq(publica.toPath().resolve("imageicon-5")), Mockito.anyString());
		assertEquals(1, renomear(semEspaco));
		assertEquals("/upload/imageicon-5", foto(ana));
		assertTrue("As outras mudam", foto(bia).matches(FOTO));

		FileStorage presa = Mockito.spy(new FileStorage(publica.getPath()));
		Mockito.doThrow(new IOException("presa")).when(presa).delete(Mockito.any(Path.class));
		assertEquals(1, renomear(presa));
		String nova = foto(ana);
		assertTrue(nova, nova.matches(FOTO));
		assertEquals("O original continua, porque não foi apagado", 3, publica.list().length);

		assertEquals(0, renomear());
		assertEquals("A cópia feita antes é aproveitada", nova, foto(ana));
		assertEquals(2, publica.list().length);
	}

	@Test
	public void aoDesligarNadaEhApagado() throws Exception {
		arquivos("imageicon-5");
		foto(ana, "/upload/imageicon-5");
		FileStorage publicados = Mockito.spy(new FileStorage(publica.getPath()));
		LegacyPictures imagens = new LegacyPictures(cenario.dao(), publicados, new FileStorage(privada.getPath()));
		Mockito.doAnswer(copia -> {
			copia.callRealMethod();
			imagens.stop();
			return null;
		}).when(publicados).copyAs(Mockito.any(), Mockito.anyString());
		assertEquals(1, imagens.rename());
		assertTrue(new File(publica, "imageicon-5").exists());
		assertEquals(Arrays.asList("imageicon-5"), imagens(foto(ana)));
	}

	/** Quem volta ao banco antigo ou importa um backup antigo traz de novo os nomes antigos. */
	@Test
	public void oBancoDevolvidoDepoisAchaAsImagens() throws Exception {
		arquivos("imageicon-5", "-.png");
		assertEquals(0, renomear());
		foto(ana, "/upload/imageicon-5");
		FieldItem item = item("<img src=\"/upload/-.png\">");
		assertEquals(0, renomear());
		assertEquals(Arrays.asList("imageicon-5"), imagens(foto(ana)));
		assertEquals(Arrays.asList("-.png"), imagens(texto(item)));
	}

	/** Quem volta à versão antiga pode trocar a foto, que é gravada com o mesmo nome. */
	@Test
	public void aFotoTrocadaNaVersaoAntigaEhAQueAparece() throws Exception {
		arquivos("imageicon-5");
		foto(ana, "/upload/imageicon-5");
		renomear();
		Files.writeString(publica.toPath().resolve("imageicon-5"), "outra foto");
		foto(ana, "/upload/imageicon-5");
		assertEquals(0, renomear());
		assertEquals(Arrays.asList("outra foto"), imagens(foto(ana)));
	}

	@Test
	public void aAnotacaoCortadaNaoImpedeOInicio() throws Exception {
		arquivos("imageicon-5");
		foto(ana, "/upload/imageicon-5");
		Files.createDirectories(privada.toPath());
		Files.write(privada.toPath().resolve(LegacyPictures.HISTORY), new byte[] { '-', '.', 'a', (byte) 0xC3 });
		assertEquals(0, renomear());
		foto(ana, "/upload/imageicon-5");
		assertEquals(0, renomear());
		assertTrue(foto(ana), foto(ana).matches(FOTO));
	}
}
