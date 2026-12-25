package org.forpdi.system.factory;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

import org.forpdi.core.company.BackupAndRestoreController;
import org.forpdi.core.company.Company;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.planning.fields.attachment.Attachment;
import org.forpdi.planning.structure.StructureLevelInstance;
import org.forpdi.system.Archive;
import org.forpdi.system.ArchiveBS;
import org.forpdi.system.FileStorage;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.hibernate.criterion.Restrictions;
import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.mockito.Mockito;

import br.com.caelum.vraptor.boilerplate.HibernateDAO;

public class LegacyUploadsTest {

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
		privada = pasta.newFolder("privada");
		System.setProperty("store.files", privada.getPath());
		a = cenario.instituicao("A");
		b = cenario.instituicao("B");
		cenario.dominio(a, "a.edu.br");
		cenario.dominio(b, "b.edu.br");
		ana = cenario.membro("ana@a.edu.br", a, AccessLevels.MANAGER);
		bia = cenario.membro("bia@b.edu.br", b, AccessLevels.MANAGER);
	}

	@After
	public void limpar() {
		System.clearProperty("store.files");
	}

	private int mover() {
		return this.mover(new FileStorage(publica.getPath()));
	}

	private int mover(FileStorage publicados) {
		cenario.novaRequisicao();
		int restantes = new LegacyUploads(cenario.dao(), publicados, new FileStorage(privada.getPath())).move();
		cenario.novaRequisicao();
		return restantes;
	}

	private void arquivo(String nome) throws IOException {
		Files.write(new File(publica, nome).toPath(), nome.getBytes(StandardCharsets.UTF_8));
	}

	/** Grava o arquivo com o nome nos bytes que um servidor com outra codificação usaria. */
	private Path arquivo(String nome, Charset codificacao, String conteudo) throws Exception {
		StringBuilder endereco = new StringBuilder(publica.toPath().toUri().toString());
		for (byte letra : nome.getBytes(codificacao)) {
			endereco.append(String.format("%%%02X", letra));
		}
		return Files.write(Path.of(new URI(endereco.toString())), conteudo.getBytes(StandardCharsets.UTF_8));
	}

	private List<String> avisos(Runnable acao) {
		List<String> avisos = new ArrayList<>();
		Handler coletor = new Handler() {
			@Override
			public void publish(LogRecord registro) {
				avisos.add(new SimpleFormatter().formatMessage(registro));
			}

			@Override
			public void flush() {
			}

			@Override
			public void close() {
			}
		};
		Logger log = Logger.getLogger(LegacyUploads.class.getName());
		log.addHandler(coletor);
		try {
			acao.run();
		} finally {
			log.removeHandler(coletor);
		}
		return avisos;
	}

	private void assertLiberado(boolean liberado, int restantes, FileStorage publicados) {
		List<String> avisos = avisos(() -> assertEquals(restantes, mover(publicados)));
		assertEquals(avisos.toString(), liberado, avisos.contains("Nenhum anexo antigo continua na pasta pública."));
		assertEquals(avisos.toString(), !liberado, avisos.stream().anyMatch(aviso -> aviso.contains("na pasta pública. Corrija")));
	}

	private Archive ler(Archive archive) {
		return cenario.dao().exists(archive.getId(), Archive.class);
	}

	private Attachment anexo(Company dona, User autor, String link) {
		return this.anexo(dona, autor, link, "ata.pdf", false);
	}

	private Attachment anexo(Company dona, User autor, String link, String nome, boolean excluido) {
		Attachment anexo = new Massa(cenario, dona, autor).com("Attachment.fileLink", link).novo(Attachment.class);
		anexo.setName(nome);
		anexo.setDeleted(excluido);
		return cenario.salvar(anexo);
	}

	private Archive anexoDoForRisco(String nome, Company dona) {
		Archive archive = new Archive();
		archive.setName(nome);
		archive.setCompany(dona);
		return cenario.salvar(archive);
	}

	private Attachment ler(Attachment anexo) {
		return cenario.dao().exists(anexo.getId(), Attachment.class);
	}

	private Archive arquivoDe(Attachment anexo) {
		String link = ler(anexo).getFileLink();
		assertTrue(link, ArchiveBS.isLink(link));
		return cenario.dao().exists(Long.valueOf(link.substring(link.lastIndexOf('/') + 1)), Archive.class);
	}

	private String conteudo(Archive archive) throws IOException {
		return new String(Files.readAllBytes(new File(privada, archive.getStoredName()).toPath()), StandardCharsets.UTF_8);
	}

	private int baixar(String host, User user, Archive archive) {
		return cenario.cabecalho("Host", host).como(user)
				.executar(BackupAndRestoreController.class, "readFile", archive.getId()).status();
	}

	@Test
	public void anexoDoPlanoSaiDaPastaPublica() throws Exception {
		arquivo("levelinstance-5_0.pdf");
		Attachment original = anexo(a, ana, "/upload/levelinstance-5_0.pdf");
		Attachment copia = anexo(a, ana, "https://a.edu.br/upload/levelinstance-5_0.pdf");
		mover();

		assertArrayEquals(new String[0], publica.list());
		Archive archive = arquivoDe(original);
		assertEquals("As cópias do plano usam o mesmo arquivo", archive.getId(), arquivoDe(copia).getId());
		assertEquals("ata.pdf", archive.getName());
		assertEquals("levelinstance-5_0.pdf", conteudo(archive));
		assertEquals(200, baixar("a.edu.br", ana, archive));
		assertEquals(404, baixar("b.edu.br", bia, archive));
	}

	@Test
	public void linksDoEnderecoAntigoDaAplicacaoSaoRenovados() {
		Attachment antigo = anexo(a, ana, "https://a.edu.br/forpdi/api/file/7");
		Attachment atual = anexo(a, ana, "/plataforma-for/api/file/8");
		cenario.novaRequisicao();
		new LegacyUploads(cenario.dao(), new FileStorage(publica.getPath()), new FileStorage(privada.getPath())).renewLinks();
		cenario.novaRequisicao();
		assertEquals("https://a.edu.br/plataforma-for/api/file/7", ler(antigo).getFileLink());
		assertEquals("/plataforma-for/api/file/8", ler(atual).getFileLink());
	}

	@Test
	public void cadaAnexoMantemOProprioNome() throws Exception {
		arquivo("levelinstance-5_1.pdf");
		String link = "/upload/levelinstance-5_1.pdf";
		Attachment excluido = anexo(a, ana, link, "rascunho.pdf", true);
		Attachment contrato = anexo(a, ana, link, "contrato.pdf", false);
		Attachment ata = anexo(a, ana, link, "ata.pdf", false);
		mover();

		assertEquals("contrato.pdf", arquivoDe(contrato).getName());
		assertEquals("ata.pdf", arquivoDe(ata).getName());
		assertFalse(arquivoDe(contrato).isDeleted());
		assertTrue("O excluído continua sem abrir", arquivoDe(excluido).isDeleted());
		assertEquals(200, baixar("a.edu.br", ana, arquivoDe(contrato)));
		assertEquals(404, baixar("a.edu.br", ana, arquivoDe(excluido)));
	}

	@Test
	public void arquivoUsadoPelosDoisModulosContinuaNosDois() throws Exception {
		arquivo("levelinstance-5_0.pdf");
		Archive doForRisco = anexoDoForRisco("levelinstance-5_0.pdf", a);
		Attachment doPlano = anexo(a, ana, "/upload/levelinstance-5_0.pdf");
		mover();
		assertArrayEquals(new String[0], publica.list());
		assertEquals("levelinstance-5_0.pdf", conteudo(arquivoDe(doPlano)));
		assertEquals("levelinstance-5_0.pdf", conteudo(cenario.dao().exists(doForRisco.getId(), Archive.class)));
	}

	@Test
	public void semPermissaoNaPastaPublicaNadaMudaAteAProximaInicializacao() throws Exception {
		arquivo("levelinstance-5_0.pdf");
		Attachment anexo = anexo(a, ana, "/upload/levelinstance-5_0.pdf");
		FileStorage bloqueada = Mockito.spy(new FileStorage(publica.getPath()));
		Mockito.doReturn(false).when(bloqueada).canDelete();
		assertEquals(1, mover(bloqueada));
		assertEquals("/upload/levelinstance-5_0.pdf", ler(anexo).getFileLink());
		assertEquals(0, privada.list().length);
		mover();
		assertEquals("levelinstance-5_0.pdf", conteudo(arquivoDe(anexo)));
	}

	@Test
	public void anexoDoForRiscoSaiDaPastaPublica() throws Exception {
		arquivo("contrato.pdf");
		arquivo("sem dono.pdf");
		Archive comDono = anexoDoForRisco("contrato.pdf", a);
		Archive semDono = anexoDoForRisco("sem dono.pdf", null);
		mover();

		assertArrayEquals(new String[0], publica.list());
		assertEquals("contrato.pdf", conteudo(cenario.dao().exists(comDono.getId(), Archive.class)));
		assertEquals("sem dono.pdf", conteudo(cenario.dao().exists(semDono.getId(), Archive.class)));
		assertEquals(200, baixar("a.edu.br", ana, comDono));
		assertEquals(404, baixar("a.edu.br", ana, semDono));
	}

	/** Na versão antiga, um plano importado em outra instituição abria os anexos do original. Isso não pode parar na atualização. */
	@Test
	public void arquivoCitadoPorDuasInstituicoesContinuaAbrindoNasDuas() throws Exception {
		arquivo("levelinstance-5_0.pdf");
		Attachment deA = anexo(a, ana, "/upload/levelinstance-5_0.pdf");
		Attachment importado = anexo(b, bia, "/upload/levelinstance-5_0.pdf");
		List<String> avisos = avisos(this::mover);
		assertTrue(avisos.toString(), avisos.stream().anyMatch(aviso -> aviso.startsWith("O anexo antigo levelinstance-5_0.pdf é usado pelas instituições")));
		assertArrayEquals(new String[0], publica.list());
		assertEquals(200, baixar("a.edu.br", ana, arquivoDe(deA)));
		assertEquals(200, baixar("b.edu.br", bia, arquivoDe(importado)));
		assertEquals("Cada uma tem o próprio registro", 404, baixar("b.edu.br", bia, arquivoDe(deA)));
	}

	@Test
	public void anexoExcluidoNaoContaComoArquivoFaltando() {
		anexo(a, ana, "/upload/levelinstance-5_0.pdf", "ata.pdf", true);
		assertFalse(avisos(this::mover).stream().anyMatch(aviso -> aviso.contains("não estão na pasta de uploads")));
		anexo(a, ana, "/upload/levelinstance-5_1.pdf");
		assertTrue(avisos(this::mover).stream().anyMatch(aviso -> aviso.startsWith("1 arquivos")));
	}

	/** O OwnerlessRecords já deu um registro a cada uma. */
	@Test
	public void osRegistrosSeparadosPorInstituicaoAbremOMesmoArquivo() throws Exception {
		arquivo("contrato.pdf");
		Archive deA = anexoDoForRisco("contrato.pdf", a);
		Archive deB = anexoDoForRisco("contrato.pdf", b);
		mover();
		assertArrayEquals(new String[0], publica.list());
		assertEquals(200, baixar("a.edu.br", ana, deA));
		assertEquals(200, baixar("b.edu.br", bia, deB));
		assertEquals(404, baixar("b.edu.br", bia, deA));
		assertEquals("contrato.pdf", conteudo(ler(deB)));
	}

	@Test
	public void exclusaoQueFalhouOuNaoAconteceuEhRefeitaNaProximaInicializacao() throws Exception {
		arquivo("levelinstance-5_0.pdf");
		arquivo("organograma.png");
		arquivo("logo.png");
		a.setLogo("/upload/logo.png");
		cenario.salvar(a);
		Attachment doPlano = anexo(a, ana, "/upload/levelinstance-5_0.pdf");
		Archive doForRisco = anexoDoForRisco("organograma.png", a);
		anexo(a, ana, "/upload/logo.png");
		FileStorage parou = Mockito.spy(new FileStorage(publica.getPath()));
		Mockito.doThrow(new IOException("parou")).when(parou).delete(Mockito.any(Path.class));
		assertEquals("Copiado, mas ainda público", 2, mover(parou));
		String link = ler(doPlano).getFileLink();
		assertTrue("Já foi copiado", ArchiveBS.isLink(link));
		assertEquals(3, publica.list().length);
		assertEquals("organograma.png", cenario.dao().exists(doForRisco.getId(), Archive.class).getPublishedName());

		assertEquals(0, mover());
		assertArrayEquals("Só o logotipo continua público", new String[] { "logo.png" }, publica.list());
		assertEquals("Não copia de novo", 3, privada.list().length);
		assertEquals(link, ler(doPlano).getFileLink());
		assertEquals("levelinstance-5_0.pdf", conteudo(arquivoDe(doPlano)));
		assertEquals(0, cenario.dao().newCriteria(Archive.class).add(Restrictions.isNotNull("publishedName")).list().size());
	}

	@Test
	public void semACopiaOOriginalNaoEhApagado() throws Exception {
		arquivo("contrato.pdf");
		Archive semCopia = new Archive();
		semCopia.setName("contrato.pdf");
		semCopia.setStoredName("sumiu.antigo");
		semCopia.setPublishedName("contrato.pdf");
		cenario.salvar(semCopia);
		assertEquals(1, mover());
		assertEquals(1, publica.list().length);
		assertEquals("contrato.pdf", cenario.dao().exists(semCopia.getId(), Archive.class).getPublishedName());
	}

	@Test
	public void arquivoPendenteECitadoPorOutroRegistroEhCopiadoAntesDeSerApagado() throws Exception {
		arquivo("contrato.pdf");
		Files.write(new File(privada, "pronta.antigo").toPath(), new byte[] { 1 });
		Archive pendente = new Archive();
		pendente.setName("contrato.pdf");
		pendente.setStoredName("pronta.antigo");
		pendente.setPublishedName("contrato.pdf");
		cenario.salvar(pendente);
		Attachment naoMovido = anexo(a, ana, "/upload/contrato.pdf");
		mover();
		assertEquals("contrato.pdf", conteudo(arquivoDe(naoMovido)));
		assertEquals(0, publica.list().length);
	}

	@Test
	public void oOriginalSoEhApagadoComACopiaNoDisco() throws Exception {
		arquivo("levelinstance-5_0.pdf");
		arquivo("contrato.pdf");
		Attachment anexo = anexo(a, ana, "/upload/levelinstance-5_0.pdf");
		anexoDoForRisco("contrato.pdf", a);
		cenario.novaRequisicao();
		FileStorage privados = Mockito.spy(new FileStorage(privada.getPath()));
		Mockito.doThrow(new IOException("disco com defeito")).when(privados).sync(Mockito.any());
		new LegacyUploads(cenario.dao(), new FileStorage(publica.getPath()), privados).move();
		cenario.novaRequisicao();
		assertEquals("Nada muda", 2, publica.list().length);
		assertEquals("/upload/levelinstance-5_0.pdf", ler(anexo).getFileLink());

		cenario.novaRequisicao();
		FileStorage saudavel = Mockito.spy(new FileStorage(privada.getPath()));
		List<String> gravados = new ArrayList<>();
		Mockito.doAnswer(chamada -> {
			assertEquals("Ainda não apagou os originais", 2, publica.list().length);
			gravados.addAll(chamada.getArgument(0));
			return chamada.callRealMethod();
		}).when(saudavel).sync(Mockito.any());
		new LegacyUploads(cenario.dao(), new FileStorage(publica.getPath()), saudavel).move();
		assertEquals(0, publica.list().length);
		assertEquals(new TreeSet<>(Arrays.asList(privada.list())), new TreeSet<>(gravados));
	}

	/** O banco pode gravar e a conexão cair antes da resposta. */
	@Test
	public void erroDepoisDaGravacaoNaoApagaAsCopias() throws Exception {
		arquivo("levelinstance-5_0.pdf");
		Attachment anexo = anexo(a, ana, "/upload/levelinstance-5_0.pdf");
		cenario.novaRequisicao();
		HibernateDAO semResposta = new HibernateDAO(cenario.sessionManager()) {
			private int quedas = 2; // o lote e a tentativa arquivo por arquivo

			@Override
			public void execute(TransactionalOperation operation) {
				super.execute(operation);
				if (privada.list().length > 0 && this.quedas-- > 0) {
					throw new IllegalStateException("A conexão caiu");
				}
			}
		};
		int restantes = new LegacyUploads(semResposta, new FileStorage(publica.getPath()), new FileStorage(privada.getPath()))
				.move();
		assertTrue("Ainda está na pasta pública", restantes > 0);
		assertEquals(1, publica.list().length);
		cenario.novaRequisicao();
		assertEquals("levelinstance-5_0.pdf", conteudo(arquivoDe(anexo)));
		mover();
		assertEquals("levelinstance-5_0.pdf", conteudo(arquivoDe(anexo)));
		assertEquals(0, publica.list().length);
	}

	@Test
	public void desligamentoInterrompeATentativaArquivoPorArquivo() throws Exception {
		for (int i = 0; i < 3; i++) {
			arquivo("levelinstance-5_" + i + ".pdf");
			anexo(a, ana, "/upload/levelinstance-5_" + i + ".pdf");
		}
		cenario.novaRequisicao();
		FileStorage privados = Mockito.spy(new FileStorage(privada.getPath()));
		LegacyUploads mudanca = new LegacyUploads(cenario.dao(), new FileStorage(publica.getPath()), privados);
		Mockito.doAnswer(chamada -> {
			mudanca.stop();
			throw new IOException("sem espaço");
		}).doCallRealMethod().when(privados).copyOf(Mockito.any());
		mudanca.move();
		assertEquals(3, publica.list().length);
		mover();
		assertEquals(0, publica.list().length);
	}

	@Test
	public void desligamentoInterrompeEntreDoisLotes() throws Exception {
		for (int i = 0; i < 205; i++) {
			arquivo("levelinstance-5_" + i + ".pdf");
			anexo(a, ana, "/upload/levelinstance-5_" + i + ".pdf");
		}
		cenario.novaRequisicao();
		FileStorage publicados = Mockito.spy(new FileStorage(publica.getPath()));
		LegacyUploads mudanca = new LegacyUploads(cenario.dao(), publicados, new FileStorage(privada.getPath()));
		Mockito.doAnswer(chamada -> {
			mudanca.stop();
			return chamada.callRealMethod();
		}).when(publicados).delete(Mockito.any(Path.class));
		mudanca.move();
		assertEquals("O segundo lote fica para a próxima inicialização", 5, publica.list().length);
		mover();
		assertEquals(0, publica.list().length);
	}

	@Test
	public void arquivoIlegivelNaoPrendeOsDemais() throws Exception {
		List<Attachment> anexos = new ArrayList<>();
		for (int i = 0; i < 205; i++) { // mais de um lote
			arquivo("levelinstance-5_" + i + ".pdf");
			anexos.add(anexo(a, ana, "/upload/levelinstance-5_" + i + ".pdf"));
		}
		File ilegivel = new File(publica, "levelinstance-5_3.pdf");
		Files.setPosixFilePermissions(ilegivel.toPath(), Collections.emptySet());
		Assume.assumeFalse("O root lê qualquer arquivo", Files.isReadable(ilegivel.toPath()));
		assertEquals(1, mover());

		assertArrayEquals(new String[] { ilegivel.getName() }, publica.list());
		assertEquals("As cópias do lote desfeito foram apagadas", 204, privada.list().length);
		assertEquals("/upload/levelinstance-5_3.pdf", ler(anexos.get(3)).getFileLink());
		assertEquals("levelinstance-5_204.pdf", conteudo(arquivoDe(anexos.get(204))));

		Files.setPosixFilePermissions(ilegivel.toPath(), PosixFilePermissions.fromString("rw-------"));
		mover();
		assertEquals("levelinstance-5_3.pdf", conteudo(arquivoDe(anexos.get(3))));
	}

	@Test
	public void fotosContinuamNaPastaPublica() throws Exception {
		arquivo("imageicon-5");
		arquivo("logo.png");
		ana.setPicture("/upload/imageicon-5");
		cenario.salvar(ana);
		a.setLogo("https://a.edu.br/upload/logo.png");
		cenario.salvar(a);
		anexo(a, ana, "/upload/logo.png");
		mover();
		assertEquals(2, publica.list().length);
	}

	@Test
	public void arquivoCopiadoDepoisEhMovidoNaInicializacaoSeguinte() throws Exception {
		Attachment anexo = anexo(a, ana, "/upload/levelinstance-5_0.pdf");
		Attachment estranho = anexo(a, ana, "/upload/..");
		assertEquals("O que não está na pasta não está público", 0, mover());
		assertEquals("/upload/levelinstance-5_0.pdf", ler(anexo).getFileLink());
		assertEquals("/upload/..", ler(estranho).getFileLink());

		arquivo("levelinstance-5_0.pdf");
		mover();
		assertEquals("levelinstance-5_0.pdf", conteudo(arquivoDe(anexo)));
		String link = ler(anexo).getFileLink();
		mover();
		assertEquals("Só é movido uma vez", link, ler(anexo).getFileLink());
		assertFalse(new File(publica, "levelinstance-5_0.pdf").exists());
	}

	/** O README manda liberar o acesso só depois desta linha do log. */
	@Test
	public void oLogSoLiberaOAcessoQuandoNadaContinuaPublico() throws Exception {
		assertLiberado(true, 0, new FileStorage(publica.getPath()));
		arquivo("contrato.pdf");
		anexoDoForRisco("contrato.pdf", a);
		FileStorage presa = Mockito.spy(new FileStorage(publica.getPath()));
		Mockito.doThrow(new IOException("sem permissão")).when(presa).delete(Mockito.any(Path.class));
		assertLiberado(false, 1, presa);
		FileStorage ilegivel = Mockito.spy(new FileStorage(publica.getPath()));
		Mockito.doThrow(new IOException("sem permissão")).when(ilegivel).list();
		List<String> avisos = avisos(() -> assertEquals(1, mover(ilegivel)));
		assertEquals(Arrays.asList("Não foi possível procurar os anexos antigos na pasta pública. Corrija a causa e reinicie."), avisos);
		assertLiberado(true, 0, new FileStorage(publica.getPath()));
	}

	/** O Java 8 gravava o nome na codificação do sistema. Na imagem Docker antiga, cada acento virava "?". */
	@Test
	public void nomeComAcentoEhEncontradoComoOServidorAntigoGravou() throws Exception {
		for (Charset codificacao : Arrays.asList(StandardCharsets.UTF_8, StandardCharsets.ISO_8859_1, StandardCharsets.US_ASCII)) {
			String nome = "relatório + ação 100% " + codificacao + ".png";
			String doPlano = "levelinstance-5_0.situação " + codificacao + ".pdf";
			arquivo(nome, codificacao, "imagem");
			arquivo(doPlano, codificacao, "plano");
			Archive imagem = anexoDoForRisco(nome, a);
			Attachment plano = anexo(a, ana, "/upload/" + doPlano);
			assertLiberado(true, 0, new FileStorage(publica.getPath()));

			assertEquals(codificacao.name(), 0, publica.list().length);
			assertEquals("imagem", conteudo(ler(imagem)));
			assertEquals(nome, ler(imagem).getName());
			assertEquals("plano", conteudo(arquivoDe(plano)));
			assertEquals(200, baixar("a.edu.br", ana, imagem));
		}
	}

	@Test
	public void nomesQueViraramOMesmoArquivoSoAbremSeForemDaMesmaInstituicao() throws Exception {
		arquivo("relatório.png", StandardCharsets.US_ASCII, "de quem gravou por último");
		arquivo("média.png", StandardCharsets.US_ASCII, "de A");
		Archive deA = anexoDoForRisco("relatório.png", a);
		Archive deB = anexoDoForRisco("relatêrio.png", b);
		Archive media = anexoDoForRisco("média.png", a);
		Archive midia = anexoDoForRisco("mídia.png", a);
		List<String> avisos = avisos(this::mover);
		assertTrue(avisos.toString(), avisos.stream().anyMatch(aviso -> aviso.startsWith("Os anexos antigos relatório.png, relatêrio.png, das instituições")));
		assertTrue(avisos.toString(), avisos.stream().anyMatch(aviso -> aviso.startsWith("Os anexos antigos média.png, mídia.png estavam no mesmo arquivo")));
		assertEquals(0, publica.list().length);
		assertNull(ler(deA).getCompany());
		assertNull(ler(deB).getCompany());
		assertEquals(200, baixar("a.edu.br", ana, media));
		assertEquals(200, baixar("a.edu.br", ana, midia));
	}

	/** Se o servidor antigo mudou de codificação, há um arquivo de cada época. */
	@Test
	public void asDuasVersoesDoMesmoNomeSaemJuntasDaPastaPublica() throws Exception {
		Path utf8 = arquivo("relatório.png", StandardCharsets.UTF_8, "em UTF-8");
		Path ascii = arquivo("relatório.png", StandardCharsets.US_ASCII, "sem acento");
		Files.setLastModifiedTime(utf8, FileTime.fromMillis(1000));
		Archive archive = anexoDoForRisco("relatório.png", a);
		Files.setPosixFilePermissions(utf8, Collections.emptySet());
		Assume.assumeFalse("O root lê qualquer arquivo", Files.isReadable(utf8));
		assertLiberado(false, 1, new FileStorage(publica.getPath()));
		assertEquals("Uma não sai sem a outra, que seria esquecida", 2, publica.list().length);

		Files.setPosixFilePermissions(utf8, PosixFilePermissions.fromString("rw-------"));
		assertLiberado(true, 0, new FileStorage(publica.getPath()));
		assertVersoes(archive, "sem acento", "em UTF-8");

		cenario.dao().delete(ler(archive));
		Files.setLastModifiedTime(arquivo("ata é.png", StandardCharsets.US_ASCII, "sem acento"), FileTime.fromMillis(1000));
		arquivo("ata é.png", StandardCharsets.UTF_8, "em UTF-8");
		Archive ata = anexoDoForRisco("ata é.png", a);
		assertLiberado(true, 0, new FileStorage(publica.getPath()));
		assertVersoes(ata, "em UTF-8", "sem acento");
	}

	@Test
	public void oLogSoCitaRegistrosQueExistem() throws Exception {
		arquivo("relatório.png", StandardCharsets.UTF_8, "em UTF-8");
		arquivo("relatório.png", StandardCharsets.US_ASCII, "sem acento");
		anexoDoForRisco("relatório.png", a);
		anexoDoForRisco("ilegivel.pdf", a);
		arquivo("ilegivel.pdf");
		File ilegivel = new File(publica, "ilegivel.pdf");
		Files.setPosixFilePermissions(ilegivel.toPath(), Collections.emptySet());
		Assume.assumeFalse("O root lê qualquer arquivo", Files.isReadable(ilegivel.toPath()));
		List<String> avisos = avisos(this::mover);
		avisos.removeIf(aviso -> !aviso.contains("Há mais de um arquivo"));
		assertEquals(avisos.toString(), 1, avisos.size());
		Archive guardado = (Archive) cenario.dao().newCriteria(Archive.class).add(Restrictions.isNull("company")).uniqueResult();
		assertTrue(avisos.toString(), avisos.get(0).contains("no registro " + guardado.getId() + " "));
	}

	/** O registro fica com a versão mais nova, e a outra não abre, mas não se perde. */
	private void assertVersoes(Archive archive, String atual, String anterior) throws IOException {
		assertEquals(0, publica.list().length);
		assertEquals(atual, conteudo(ler(archive)));
		Archive guardado = (Archive) cenario.dao().newCriteria(Archive.class).add(Restrictions.ne("id", archive.getId()))
				.add(Restrictions.eq("name", archive.getName())).uniqueResult();
		assertEquals(anterior, conteudo(guardado));
		assertEquals("Ninguém abre a outra versão", 404, baixar("a.edu.br", ana, guardado));
	}

	@Test
	public void aVersaoQueEhAUnicaDeOutroNomeFicaComEle() throws Exception {
		Files.setLastModifiedTime(arquivo("relatório.pdf", StandardCharsets.UTF_8, "de X"), FileTime.fromMillis(1000));
		arquivo("relatõrio.pdf", StandardCharsets.US_ASCII, "de Y");
		Archive x = anexoDoForRisco("relatório.pdf", a);
		Archive y = anexoDoForRisco("relatõrio.pdf", a);
		assertLiberado(true, 0, new FileStorage(publica.getPath()));
		assertEquals("de X", conteudo(ler(x)));
		assertEquals("de Y", conteudo(ler(y)));
	}

	@Test
	public void cadaNomeFicaComAVersaoQueSoElePodeTer() throws Exception {
		for (String nome : new String[] { "relatório.pdf", "relatõrio.pdf" }) {
			Files.setLastModifiedTime(arquivo(nome, StandardCharsets.UTF_8, nome), FileTime.fromMillis(1000));
		}
		arquivo("relatório.pdf", StandardCharsets.US_ASCII, "de um dos dois");
		Archive x = anexoDoForRisco("relatório.pdf", a);
		Archive y = anexoDoForRisco("relatõrio.pdf", a);
		assertLiberado(true, 0, new FileStorage(publica.getPath()));
		assertEquals("relatório.pdf", conteudo(ler(x)));
		assertEquals("relatõrio.pdf", conteudo(ler(y)));
		assertEquals("Nada se perde", 3, privada.list().length);
	}

	@Test
	public void aFotoMaisNovaDeNomeParecidoNaoVaiParaOAnexo() throws Exception {
		Files.setLastModifiedTime(arquivo("báp.png", StandardCharsets.UTF_8, "anexo"), FileTime.fromMillis(1000));
		arquivo("bíp.png", StandardCharsets.US_ASCII, "foto");
		ana.setPicture("/upload/bíp.png");
		cenario.salvar(ana);
		Archive anexo = anexoDoForRisco("báp.png", a);
		assertLiberado(true, 0, new FileStorage(publica.getPath()));
		assertEquals("anexo", conteudo(ler(anexo)));
		assertArrayEquals("A foto continua pública", new String[] { "b?p.png" }, publica.list());
	}

	@Test
	public void fotoEAnexoQueSeConfundemImpedemALiberacao() throws Exception {
		arquivo("médico.png", StandardCharsets.UTF_8, "anexo");
		Path aFoto = arquivo("médico.png", StandardCharsets.US_ASCII, "foto");
		ana.setPicture("/upload/médico.png");
		cenario.salvar(ana);
		Archive anexo = anexoDoForRisco("médico.png", a);
		assertLiberado(false, 2, new FileStorage(publica.getPath()));
		assertEquals("Nada é apagado", 2, publica.list().length);
		String orientacao = "Troque a imagem no sistema, retire da pasta só a antiga e reinicie.";
		assertTrue(avisos(this::mover).stream().anyMatch(aviso -> aviso.endsWith(orientacao)));
		assertNull(ler(anexo).getStoredName());

		// O log manda trocar a imagem no sistema e retirar da pasta só a antiga.
		User dona = cenario.dao().exists(ana.getId(), User.class);
		dona.setPicture(null);
		cenario.salvar(dona);
		Files.delete(aFoto);
		assertLiberado(true, 0, new FileStorage(publica.getPath()));
		assertEquals(0, publica.list().length);
		assertEquals("anexo", conteudo(ler(anexo)));
	}

	@Test
	public void aFotoComNomeParecidoNaoEhLevadaComoOutraVersao() throws Exception {
		arquivo("médico.png", StandardCharsets.UTF_8, "anexo");
		Path foto = arquivo("mádico.png", StandardCharsets.US_ASCII, "foto");
		Files.setLastModifiedTime(foto, FileTime.fromMillis(1000));
		ana.setPicture("/upload/mádico.png");
		cenario.salvar(ana);
		Archive anexo = anexoDoForRisco("médico.png", a);
		assertLiberado(true, 0, new FileStorage(publica.getPath()));
		assertArrayEquals(new String[] { "m?dico.png" }, publica.list());
		assertEquals("anexo", conteudo(ler(anexo)));
		assertEquals("A foto não é copiada", 1, privada.list().length);
	}

	@Test
	public void atalhoParaForaDaPastaNaoEhSeguido() throws Exception {
		Path alheio = Files.write(pasta.getRoot().toPath().resolve("alheio.txt"), new byte[] { 1 });
		Files.createSymbolicLink(publica.toPath().resolve("contrato.pdf"), alheio);
		Archive anexo = anexoDoForRisco("contrato.pdf", a);
		mover();
		assertNull(ler(anexo).getStoredName());
		assertEquals(0, privada.list().length);
	}

	@Test
	public void nomeEmCodificacaoDesconhecidaImpedeALiberacao() throws Exception {
		Path arquivo = arquivo("relatório.png", Charset.forName("IBM850"), "imagem");
		Archive archive = anexoDoForRisco("relatório.png", a);
		assertLiberado(false, 1, new FileStorage(publica.getPath()));
		assertNull(ler(archive).getStoredName());
		Files.move(arquivo, arquivo.resolveSibling("relatório.png"));
		assertLiberado(true, 0, new FileStorage(publica.getPath()));
		assertEquals("imagem", conteudo(ler(archive)));
	}
}
