package org.forpdi.core.user;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.util.Date;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.hibernate.criterion.Projections;
import org.apache.commons.mail.EmailException;
import org.forpdi.core.company.Company;
import org.forpdi.core.company.CompanyDomain;
import org.forpdi.core.company.CompanyUser;
import org.forpdi.core.jobs.EmailSenderTask;
import org.forpdi.core.jobs.NotificationEmail;
import org.forpdi.core.user.auth.PasswordHasher;
import org.forpdi.core.user.auth.RateLimiter;
import org.forpdi.core.user.auth.SecureTokens;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.core.user.authz.permission.ExportDataPermission;
import org.forpdi.core.user.authz.permission.ManageUsersPermission;
import org.forpdi.core.utils.BrazilianDate;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Resposta;
import org.hibernate.criterion.Restrictions;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

public class UserControllerTest {

	private static final Class<UserController> CONTROLLER = UserController.class;

	@Rule
	public Cenario cenario = new Cenario();

	private Company a;
	private Company b;
	private CompanyDomain dominioA;
	private User chefe;
	private User colaborador;
	private User deFora;
	private User raiz;
	private EmailSenderTask emails;

	@Before
	public void preparar() {
		cenario.fixar(RateLimiter.class, new RateLimiter());
		emails = Mockito.mock(EmailSenderTask.class);
		cenario.fixar(EmailSenderTask.class, emails);
		a = cenario.instituicao("A");
		b = cenario.instituicao("B");
		dominioA = cenario.dominio(a, "a.edu.br");
		chefe = cenario.membro("chefe@a.edu.br", a, AccessLevels.COMPANY_ADMIN);
		colaborador = cenario.membro("ana@a.edu.br", a, AccessLevels.COLABORATOR);
		deFora = cenario.membro("bia@b.edu.br", b, AccessLevels.COLABORATOR);
		raiz = cenario.usuario("raiz@sistema", AccessLevels.SYSTEM_ADMIN);
		cenario.em(dominioA);
	}

	private String edicao(User user, int nivel, String senha) {
		return "{\"user\":{\"id\":" + user.getId() + ",\"name\":\"Novo\",\"email\":\"" + user.getEmail()
				+ "\",\"accessLevel\":" + nivel + "}" + (senha == null ? "" : ",\"passwordNew\":\"" + senha + "\"") + "}";
	}

	private User ler(User user) {
		cenario.novaRequisicao();
		return cenario.dao().exists(user.getId(), User.class);
	}

	private int nivelEm(User user, Company company) {
		cenario.novaRequisicao();
		CompanyUser vinculo = (CompanyUser) cenario.dao().newCriteria(CompanyUser.class)
				.add(Restrictions.eq("user", user)).add(Restrictions.eq("company", company)).uniqueResult();
		return vinculo == null ? -1 : vinculo.getAccessLevel();
	}

	private void assertRecusada(Resposta resposta) {
		assertFalse(resposta.toString(), resposta.sucesso());
	}

	@Test
	public void colaboradorNaoEditaOutrosNemSePromove() {
		cenario.como(colaborador);
		assertEquals(401, cenario.enviarJson(CONTROLLER, "editUser", edicao(raiz, 100, "senha-nova-1")).status());
		assertEquals(401, cenario.enviarJson(CONTROLLER, "editUser", edicao(colaborador, 100, null)).status());
		assertNull(ler(raiz).getPassword());
	}

	@Test
	public void quemGerenciaUsuariosNaoConcedeNivelMaiorQueOProprio() {
		cenario.conceder(colaborador, a, ManageUsersPermission.class);
		User outro = cenario.membro("leo@a.edu.br", a, AccessLevels.COLABORATOR);
		cenario.como(colaborador);
		assertRecusada(cenario.enviarJson(CONTROLLER, "editUser", edicao(outro, 50, null)));
		assertRecusada(cenario.executar(CONTROLLER, "updateUserField", outro.getId(), "accessLevel", "50"));
		assertRecusada(cenario.executar(CONTROLLER, "save", "X", "x@a.edu.br", 50));
		assertRecusada(cenario.executar(CONTROLLER, "register", "X", "x@a.edu.br", "senha-forte", 100));
		assertRecusada(cenario.executar(CONTROLLER, "importUsers", new String[] { "X" }, new String[] { "x@a.edu.br" },
				new Integer[] { 50 }));
		assertEquals("Não edita quem tem nível maior", 404,
				cenario.enviarJson(CONTROLLER, "editUser", edicao(chefe, 15, null)).status());
		assertEquals(AccessLevels.COLABORATOR.getLevel(), nivelEm(outro, a));
	}

	@Test
	public void administradorDaInstituicaoNaoCriaAdministradorDoSistema() {
		cenario.como(chefe);
		assertRecusada(cenario.enviarJson(CONTROLLER, "editUser", edicao(colaborador, 100, null)));
		assertRecusada(cenario.enviarJson(CONTROLLER, "editUser", edicao(colaborador, 77, null)));
		assertTrue(cenario.enviarJson(CONTROLLER, "editUser", edicao(colaborador, 30, null)).sucesso());
		assertEquals(30, nivelEm(colaborador, a));
		assertEquals("O nível global não muda", 0, ler(colaborador).getAccessLevel());
	}

	@Test
	public void nivelGlobalAntigoNaoDesfazORebaixamento() {
		User antigo = cenario.usuario("antigo@a.edu.br", AccessLevels.COMPANY_ADMIN);
		cenario.vincular(antigo, a, AccessLevels.COMPANY_ADMIN);
		cenario.como(chefe);
		assertTrue(cenario.enviarJson(CONTROLLER, "editUser", edicao(antigo, 15, null)).sucesso());
		int exibido = cenario.executar(CONTROLLER, "retrieveUserProfile", antigo.getId()).dados().getAsJsonObject()
				.get("accessLevel").getAsInt();
		assertEquals(15, exibido);
		assertTrue(cenario.enviarJson(CONTROLLER, "editUser", edicao(antigo, exibido, null)).sucesso());
		assertEquals(15, nivelEm(antigo, a));
	}

	@Test
	public void nivelGlobalSoGuardaOAdministradorDoSistema() {
		cenario.como(raiz);
		assertTrue(cenario.enviarJson(CONTROLLER, "editUser", edicao(colaborador, 50, null)).sucesso());
		assertEquals(0, ler(colaborador).getAccessLevel());
		assertEquals(50, nivelEm(colaborador, a));
		assertTrue(cenario.enviarJson(CONTROLLER, "editUser", edicao(colaborador, 100, null)).sucesso());
		assertEquals(100, ler(colaborador).getAccessLevel());
		assertTrue(cenario.enviarJson(CONTROLLER, "editUser", edicao(colaborador, 15, null)).sucesso());
		assertEquals(0, ler(colaborador).getAccessLevel());
		assertEquals(15, nivelEm(colaborador, a));
	}

	@Test
	public void administradorNaoAlcancaUsuariosDeOutraInstituicao() {
		cenario.como(chefe);
		assertEquals(404, cenario.enviarJson(CONTROLLER, "editUser", edicao(deFora, 15, "senha-nova-1")).status());
		assertEquals(404, cenario.executar(CONTROLLER, "updateUserField", deFora.getId(), "name", "X").status());
		assertEquals(404, cenario.executar(CONTROLLER, "resendInvitation", deFora.getId()).status());
		assertEquals(404, cenario.executar(CONTROLLER, "removeUser", deFora.getId()).status());
		assertEquals(404, cenario.executar(CONTROLLER, "blockUser", deFora.getId()).status());
		assertEquals(404, cenario.executar(CONTROLLER, "retrieveUsers", deFora.getId()).status());
		assertEquals(404, cenario.executar(CONTROLLER, "retrieveUserProfile", deFora.getId()).status());
		assertEquals(404, cenario.executar(CONTROLLER, "listPermissions", deFora.getId()).status());
		assertEquals(404, cenario.executar(CONTROLLER, "updateNotificationSettings", deFora.getId(), 1).status());
	}

	@Test
	public void contaCompartilhadaSoEhAlteradaPeloDono() {
		cenario.vincular(deFora, a, AccessLevels.COLABORATOR);
		cenario.como(chefe);
		Resposta senha = cenario.enviarJson(CONTROLLER, "editUser", edicao(deFora, 15, "senha-nova-1"));
		assertRecusada(senha);
		assertRecusada(cenario.executar(CONTROLLER, "updateUserField", deFora.getId(), "name", "X"));
		assertNull(ler(deFora).getPassword());

		assertTrue("O nível nesta instituição pode mudar",
				cenario.enviarJson(CONTROLLER, "editUser", edicao(deFora, 30, null)).sucesso());
		assertEquals(30, nivelEm(deFora, a));
		assertEquals(15, nivelEm(deFora, b));

		assertTrue(cenario.executar(CONTROLLER, "removeUser", deFora.getId()).sucesso());
		assertFalse("A conta continua existindo na outra instituição", ler(deFora).isDeleted());
		assertEquals(15, nivelEm(deFora, b));
	}

	@Test
	public void senhaDeQuemTemMaisPermissoesNaoEhAlterada() {
		cenario.conceder(colaborador, a, ManageUsersPermission.class);
		User outro = cenario.membro("leo@a.edu.br", a, AccessLevels.COLABORATOR);
		cenario.como(colaborador);
		assertTrue(cenario.enviarJson(CONTROLLER, "editUser", edicao(outro, 15, "senha-nova-1")).sucesso());

		String senha = ler(outro).getPassword();
		cenario.conceder(outro, a, ExportDataPermission.class);
		assertRecusada(cenario.enviarJson(CONTROLLER, "editUser", edicao(outro, 15, "senha-nova-2")));
		assertRecusada(cenario.executar(CONTROLLER, "updateUserField", outro.getId(), "name", "X"));
		assertEquals(senha, ler(outro).getPassword());

		cenario.como(chefe);
		assertTrue(cenario.enviarJson(CONTROLLER, "editUser", edicao(outro, 15, "senha-nova-2")).sucesso());
	}

	@Test
	public void cadastrarEmailExistenteNaoTrocaASenha() {
		User gravada = ler(deFora);
		String hash = PasswordHasher.hash("senha-da-bia");
		gravada.setPassword(hash);
		cenario.dao().persist(gravada);

		cenario.como(chefe);
		assertTrue(cenario.executar(CONTROLLER, "register", "Outra", "bia@b.edu.br", "senha-do-invasor", 15).sucesso());
		assertTrue(cenario.executar(CONTROLLER, "save", "Outra", "bia@b.edu.br", 15).sucesso());

		User depois = ler(deFora);
		assertEquals(hash, depois.getPassword());
		assertEquals(deFora.getName(), depois.getName());
		assertNull("Conta ativa não recebe convite", depois.getInviteToken());
	}

	private Resposta entrar(CompanyDomain dominio, String senha) {
		return cenario.em(dominio).anonimo().executar(CONTROLLER, "login", "leo@exemplo.br", senha);
	}

	private boolean temAcesso(CompanyDomain dominio) {
		return cenario.em(dominio).executar(CONTROLLER, "fetchSession").sucesso();
	}

	@Test
	public void senhaDefinidaPeloAdministradorSoValeNaInstituicaoDele() throws Exception {
		CompanyDomain dominioB = cenario.dominio(b, "b.edu.br");
		User chefeDeB = cenario.membro("chefe@b.edu.br", b, AccessLevels.COMPANY_ADMIN);
		cenario.em(dominioA).como(chefe);
		assertTrue(cenario.executar(CONTROLLER, "register", "Leo", "leo@exemplo.br", "senha-do-chefe", 15).sucesso());
		cenario.em(dominioB).como(chefeDeB);
		Resposta vinculo = cenario.executar(CONTROLLER, "save", "Leo", "leo@exemplo.br", 15);
		assertTrue(vinculo.toString(), vinculo.sucesso());

		assertRecusada(entrar(dominioB, "senha-do-chefe"));
		Resposta emA = entrar(dominioA, "senha-do-chefe");
		assertTrue("Continua entrando onde já entrava: " + emA, emA.sucesso());
		assertTrue(temAcesso(dominioA));
		assertFalse("A sessão de A não serve em B", temAcesso(dominioB));

		cenario.em(dominioA);
		String perfil = "{\"user\":{\"name\":\"Leo\",\"email\":\"%s\"},\"passwordCurrent\":\"senha-do-chefe\"%s}";
		assertRecusada(cenario.enviarJson(CONTROLLER, "updateProfile", String.format(perfil, "chefe-leo@a.edu.br", "")));
		assertTrue(cenario.enviarJson(CONTROLLER, "updateProfile", String.format(perfil, "leo@exemplo.br",
				",\"passwordNew\":\"outra-do-chefe\",\"passwordNewTo\":\"outra-do-chefe\"")).sucesso());
		assertRecusada(entrar(dominioB, "outra-do-chefe"));

		User leo = cenario.executarBS(UserBS.class).existsByEmail("leo@exemplo.br");
		String pedido = cenario.executarBS(UserBS.class).requestRecover(leo).getRawToken();
		assertTrue(cenario.executarBS(UserBS.class).resetPassword("senha-do-leo", pedido));
		assertTrue(entrar(dominioB, "senha-do-leo").sucesso());
		assertTrue(entrar(dominioA, "senha-do-leo").sucesso());
	}

	@Test
	public void senhaTrocadaPeloAdministradorSoValeNaInstituicaoDele() throws Exception {
		CompanyDomain dominioB = cenario.dominio(b, "b.edu.br");
		User leo = cenario.membro("leo@exemplo.br", a, AccessLevels.COLABORATOR);
		cenario.em(dominioA).como(chefe);
		assertTrue(cenario.enviarJson(CONTROLLER, "editUser", edicao(leo, 15, "senha-do-chefe")).sucesso());
		cenario.vincular(leo, b, AccessLevels.COLABORATOR);
		assertRecusada(entrar(dominioB, "senha-do-chefe"));
		assertTrue(entrar(dominioA, "senha-do-chefe").sucesso());
	}

	@Test
	public void aPropriaContaSoTrocaEmailESenhaPeloPerfil() {
		definirSenha(chefe, "senha-atual");
		cenario.como(chefe);
		assertRecusada(cenario.enviarJson(CONTROLLER, "editUser", edicao(chefe, 50, "senha-nova-1")));
		assertRecusada(cenario.enviarJson(CONTROLLER, "editUser",
				edicao(chefe, 50, null).replace("chefe@a.edu.br", "outro@a.edu.br")));
		assertTrue(cenario.enviarJson(CONTROLLER, "editUser", edicao(chefe, 50, null)).sucesso());
		assertNotNull(cenario.executarBS(UserBS.class).authenticate("chefe@a.edu.br", "senha-atual"));
	}

	@Test
	public void convidadoConcluiOCadastro() {
		cenario.como(chefe);
		assertTrue(cenario.executar(CONTROLLER, "save", "Convidada", "nova@a.edu.br", 15).sucesso());
		User convidada = (User) cenario.dao().newCriteria(User.class).add(Restrictions.eq("email", "nova@a.edu.br"))
				.uniqueResult();
		ArgumentCaptor<NotificationEmail> convite = ArgumentCaptor.forClass(NotificationEmail.class);
		Mockito.verify(emails).add(convite.capture());
		Matcher link = Pattern.compile("#/register/([\\w-]+)").matcher(convite.getValue().getBody());
		assertTrue(link.find());
		String token = link.group(1);

		cenario.anonimo();
		assertTrue(cenario.executar(CONTROLLER, "canRegister", token).sucesso());
		Resposta invalida = cenario.executar(CONTROLLER, "registerUser", cadastro(), "31/02/1980", token);
		assertEquals("Data inválida. Use o formato dd/mm/aaaa.", invalida.json().get("message").getAsString());
		Resposta resposta = cenario.executar(CONTROLLER, "registerUser", cadastro(), "01/01/1980", token);
		assertTrue(resposta.toString(), resposta.sucesso());

		convidada = ler(convidada);
		assertTrue(convidada.isActive());
		assertTrue("O link do convite só chega por e-mail", convidada.isEmailVerified());
		assertNull("O telefone em branco não pode impedir o próximo cadastro", convidada.getCellphone());
		assertEquals("01/01/1980", BrazilianDate.format(convidada.getBirthdate()));
		assertTrue(PasswordHasher.matches("senha-da-convidada", convidada.getPassword()));
		assertRecusada(cenario.executar(CONTROLLER, "registerUser", cadastro(), "01/01/1980", token));

		cenario.como(chefe);
		assertTrue(cenario.executar(CONTROLLER, "updateUserField", convidada.getId(), "birthdate", "02/03/1981").sucesso());
		assertEquals("02/03/1981", BrazilianDate.format(ler(convidada).getBirthdate()));
	}

	/** A recusa revela que o CPF é de alguém, mesmo de outra instituição. */
	@Test
	public void conviteNaoServeParaDescobrirQuemTemCadastro() {
		User alheio = cenario.membro("alheio@b.edu.br", b, AccessLevels.COLABORATOR);
		alheio.setCpf("111.111.111-11");
		cenario.salvar(alheio);
		User convidado = cenario.membro("novo@a.edu.br", a, AccessLevels.COLABORATOR);
		String convite = "convite-do-novo";
		convidado.setInviteToken(SecureTokens.digest(convite));
		convidado.setInviteExpiration(new java.util.Date(System.currentTimeMillis() + 60000));
		cenario.salvar(convidado);
		cenario.anonimo();
		User repetido = cadastro();
		repetido.setCpf("111.111.111-11");
		for (int i = 0; i < 10; i++) {
			assertTrue(cenario.executar(CONTROLLER, "registerUser", repetido, "01/01/1980", convite).corpo().contains("CPF"));
		}
		for (User dados : new User[] { repetido, cadastro() }) {
			Resposta resposta = cenario.executar(CONTROLLER, "registerUser", dados, "01/01/1980", convite);
			assertTrue(resposta.toString(), resposta.corpo().contains("Muitas tentativas"));
		}
	}

	private static User cadastro() {
		User dados = new User();
		dados.setName("Convidada");
		dados.setCpf("123.456.789-09");
		dados.setCellphone("");
		dados.setPassword("senha-da-convidada");
		return dados;
	}

	@Test
	public void permissoesExigemAdministracaoDeUsuarios() {
		String json = "{\"permissions\":{\"list\":[{\"user\":{\"id\":%d},\"permission\":\"%s\",\"revoked\":false}]}}";
		String exportar = ExportDataPermission.class.getCanonicalName();

		cenario.como(colaborador);
		assertEquals(401, salvarPermissao(json, colaborador, exportar).status());

		cenario.conceder(colaborador, a, ManageUsersPermission.class);
		User outro = cenario.membro("leo@a.edu.br", a, AccessLevels.COLABORATOR);
		cenario.como(colaborador);
		assertRecusada(salvarPermissao(json, colaborador, exportar));
		assertRecusada("Só concede o que tem", json, outro, exportar);
		assertTrue(salvarPermissao(json, outro, ManageUsersPermission.class.getCanonicalName()).sucesso());

		cenario.como(chefe);
		assertTrue(salvarPermissao(json, outro, exportar).sucesso());
		assertRecusada("Outra instituição", json, deFora, exportar);
		assertRecusada("Permissão inexistente", json, outro, "java.lang.String");
	}

	private Resposta salvarPermissao(String json, User alvo, String permissao) {
		return cenario.enviarJson(CONTROLLER, "saveUserPermissions", String.format(json, alvo.getId(), permissao));
	}

	private void assertRecusada(String mensagem, String json, User alvo, String permissao) {
		assertFalse(mensagem, salvarPermissao(json, alvo, permissao).sucesso());
	}

	@Test
	public void dadosPessoaisSoAparecemParaQuemAdministraUsuarios() {
		cenario.como(colaborador);
		Resposta lista = cenario.executar(CONTROLLER, "listUsers", 1, 10);
		assertTrue(lista.toString(), lista.sucesso());
		assertFalse(lista.corpo(), lista.corpo().contains("cpf"));
		assertFalse(cenario.executar(CONTROLLER, "retrieveUserProfile", chefe.getId()).corpo().contains("cpf"));
		assertTrue(cenario.executar(CONTROLLER, "retrieveUserProfile", colaborador.getId()).corpo().contains("cpf"));

		cenario.como(chefe);
		assertTrue(cenario.executar(CONTROLLER, "listUsers", 1, 10).corpo().contains("cpf"));
	}

	@Test
	public void dadosPessoaisDeContaCompartilhadaNaoAparecem() {
		User sozinha = cenario.membro("so@a.edu.br", a, AccessLevels.COLABORATOR);
		cenario.como(chefe);
		Resposta convite = cenario.executar(CONTROLLER, "save", "Bia", deFora.getEmail(), 15);
		assertTrue(convite.toString(), convite.sucesso());
		assertDadosOmitidos(convite);
		assertDadosOmitidos(cenario.executar(CONTROLLER, "register", "Bia", deFora.getEmail(), "senha-forte", 15));
		assertDadosOmitidos(cenario.executar(CONTROLLER, "retrieveUserProfile", deFora.getId()));
		assertDadosOmitidos(cenario.executar(CONTROLLER, "listUsers", 1, 10));
		assertTrue(cenario.executar(CONTROLLER, "listUsers", 1, 10).corpo().contains(sozinha.getCpf()));

		cenario.como(deFora);
		assertTrue(cenario.executar(CONTROLLER, "retrieveUserProfile", deFora.getId()).corpo().contains(deFora.getCpf()));
	}

	@Test
	public void contaVinculadaSoEhAdministradaDepoisQueAPessoaEntra() throws Exception {
		CompanyDomain dominioB = cenario.dominio(b, "b.edu.br");
		User chefeDeB = cenario.membro("chefe@b.edu.br", b, AccessLevels.COMPANY_ADMIN);
		definirSenha(deFora, "senha-da-bia");
		cenario.em(dominioA).como(chefe);
		assertTrue(cenario.executar(CONTROLLER, "save", "Bia", deFora.getEmail(), 15).sucesso());
		cenario.em(dominioB).como(chefeDeB);
		assertTrue(cenario.executar(CONTROLLER, "removeUser", deFora.getId()).sucesso());

		cenario.em(dominioA).como(chefe);
		assertDadosOmitidos(cenario.executar(CONTROLLER, "retrieveUserProfile", deFora.getId()));
		assertDadosOmitidos(cenario.executar(CONTROLLER, "listUsers", 1, 10));
		assertRecusada(cenario.enviarJson(CONTROLLER, "editUser", edicao(deFora, 15, "senha-do-chefe")));
		assertTrue("O nível nesta instituição pode mudar",
				cenario.enviarJson(CONTROLLER, "editUser", edicao(deFora, 30, null)).sucesso());

		assertTrue(cenario.anonimo().executar(CONTROLLER, "login", deFora.getEmail(), "senha-da-bia").sucesso());
		cenario.como(chefe);
		assertTrue(cenario.executar(CONTROLLER, "retrieveUserProfile", deFora.getId()).corpo().contains(deFora.getCpf()));
		assertTrue(cenario.enviarJson(CONTROLLER, "editUser", edicao(deFora, 30, "senha-do-chefe")).sucesso());
	}

	@Test
	public void contaExcluidaNaoLevaOsDadosPessoaisParaOutraInstituicao() {
		CompanyDomain dominioB = cenario.dominio(b, "b.edu.br");
		User chefeDeB = cenario.membro("chefe@b.edu.br", b, AccessLevels.COMPANY_ADMIN);
		deFora.setPhone("(35) 3000-0000");
		deFora.setDepartment("Reitoria");
		deFora.setBirthdate(BrazilianDate.parse("01/01/1980"));
		cenario.salvar(deFora);
		cenario.em(dominioB).como(chefeDeB);
		assertTrue(cenario.executar(CONTROLLER, "removeUser", deFora.getId()).sucesso());
		User excluida = ler(deFora);
		assertTrue(excluida.isDeleted());
		assertNull(excluida.getPhone());
		assertNull(excluida.getBirthdate());

		excluida.setPhone("(35) 3000-0000"); // excluída por uma versão anterior
		cenario.salvar(excluida);
		cenario.em(dominioA).como(chefe);
		Resposta convite = cenario.executar(CONTROLLER, "save", "Bia", deFora.getEmail(), 15);
		assertTrue(convite.toString(), convite.sucesso());
		assertFalse(convite.corpo(), convite.corpo().contains("3000-0000"));
	}

	@Test
	public void listaMostraOsDadosAoProprioUsuarioEAoAdministradorDoSistema() {
		cenario.vincular(chefe, b, AccessLevels.COLABORATOR);
		cenario.como(chefe);
		assertTrue(cenario.executar(CONTROLLER, "listUsers", 1, 10).corpo().contains(chefe.getCpf()));
		cenario.como(raiz);
		assertTrue(cenario.executar(CONTROLLER, "listUsers", 1, 10).corpo().contains(chefe.getCpf()));
		User outroChefe = cenario.membro("chefe2@a.edu.br", a, AccessLevels.COMPANY_ADMIN);
		cenario.como(outroChefe);
		assertFalse(cenario.executar(CONTROLLER, "listUsers", 1, 10).corpo().contains(chefe.getCpf()));
	}

	@Test
	public void contaDoAdministradorDoSistemaNaoEhVinculadaPorOutros() {
		cenario.como(chefe);
		assertRecusada(cenario.executar(CONTROLLER, "save", "Outro nome", raiz.getEmail(), 15));
		assertRecusada(cenario.executar(CONTROLLER, "register", "Outro nome", raiz.getEmail(), "senha-forte", 15));
		assertRecusada(cenario.executar(CONTROLLER, "importUsers", new String[] { "Outro nome" },
				new String[] { raiz.getEmail() }, new Integer[] { 15 }));
		assertEquals(-1, nivelEm(raiz, a));
		assertEquals(raiz.getName(), ler(raiz).getName());

		cenario.vincular(raiz, a, AccessLevels.COLABORATOR); // vínculo de uma versão anterior
		cenario.como(chefe);
		assertFalse(cenario.executar(CONTROLLER, "listUsers", 1, 10).corpo().contains(raiz.getCpf()));
		assertFalse(cenario.executar(CONTROLLER, "retrieveUserProfile", raiz.getId()).corpo().contains(raiz.getCpf()));
	}

	@Test
	public void senhaCadastradaPeloAdministradorDoSistemaValeEmTodasAsInstituicoes() {
		cenario.como(raiz);
		assertTrue(cenario.executar(CONTROLLER, "register", "Leo", "leo@exemplo.br", "senha-forte", 15).sucesso());
		assertTrue(cenario.executarBS(UserBS.class).existsByEmail("leo@exemplo.br").hasOwnPassword());
	}

	/** Para o MySQL, "vitima@" e "vítima@" são iguais, mas são caixas postais diferentes. */
	@Test
	public void contaComEmailQuaseIgualNaoEhConfundida() {
		User outra = cenario.membro("vítima@a.edu.br", b, AccessLevels.COLABORATOR);
		definirSenha(outra, "senha-da-outra");
		cenario.em(dominioA).como(chefe);
		for (Resposta resposta : new Resposta[] { cenario.executar(CONTROLLER, "save", "Vítima", "vitima@a.edu.br", 50),
				cenario.executar(CONTROLLER, "register", "Vítima", "vitima@a.edu.br", "senha-forte", 50) }) {
			assertRecusada(resposta);
			assertTrue(resposta.toString(), resposta.corpo().contains("quase igual"));
		}
		assertEquals(-1, nivelEm(outra, a));
		UserBS bs = cenario.executarBS(UserBS.class);
		assertNull(bs.existsByEmail("vitima@a.edu.br"));
		assertNull(bs.authenticate("vitima@a.edu.br", "senha-da-outra"));
		assertNotNull("Maiúsculas não importam", bs.authenticate("VÍTIMA@a.edu.br ", "senha-da-outra"));

		definirSenha(colaborador, "senha-atual");
		cenario.como(colaborador);
		Resposta parecido = trocarEmail("vitima@a.edu.br", "senha-atual");
		assertRecusada(parecido);
		assertTrue(parecido.toString(), parecido.corpo().contains("E-MAIL já está cadastrado"));
		assertRecusada(trocarEmail("vítima@a.edu.br", "senha-atual"));
		assertTrue("Pode corrigir os acentos do próprio e-mail", trocarEmail("aná@a.edu.br", "senha-atual").sucesso());
	}

	@Test
	public void importacaoRecusaEmailsQuaseIguaisAntesDeCadastrar() {
		cenario.como(chefe);
		Resposta resposta = cenario.executar(CONTROLLER, "importUsers", new String[] { "João", "Joao" },
				new String[] { "joão@a.edu.br", "joao@a.edu.br" }, new Integer[] { 15, 15 });
		assertRecusada(resposta);
		assertTrue(resposta.toString(), resposta.corpo().contains("quase iguais"));
		assertNull(cenario.executarBS(UserBS.class).existsByEmail("joão@a.edu.br"));
	}

	@Test
	public void umaLinhaRepetidaNaImportacaoGeraUmConviteSo() {
		EmailSenderTask fila = cenario.fixar(EmailSenderTask.class, Mockito.mock(EmailSenderTask.class));
		cenario.em(dominioA).como(chefe);
		String[] nomes = { "Léo", "Léo", "Eva" };
		String[] emails = { "leo@a.edu.br", " LEO@a.edu.br", "eva@a.edu.br" };
		Resposta recusa = cenario.executar(CONTROLLER, "importUsers", nomes, emails, new Integer[] { 15, 30, 15 });
		assertRecusada(recusa);
		assertTrue(recusa.toString(), recusa.corpo().contains("dois níveis de acesso"));
		Mockito.verify(fila, Mockito.never()).add(Mockito.any());
		assertTrue(cenario.executar(CONTROLLER, "importUsers", nomes, emails, new Integer[] { 15, 15, 15 }).sucesso());
		Mockito.verify(fila, Mockito.times(2)).add(Mockito.any());
	}

	/** Quem está bloqueado não recebe e-mails, e um convite novo invalidaria o link que a pessoa já tem. */
	@Test
	public void oConviteDeQuemEstaBloqueadoNaoEhReenviado() {
		cenario.em(dominioA).como(chefe);
		assertTrue(cenario.executar(CONTROLLER, "save", "Léo", "leo@a.edu.br", 15).sucesso());
		User leo = cenario.executarBS(UserBS.class).existsByEmail("leo@a.edu.br");
		assertTrue(cenario.executar(CONTROLLER, "resendInvitation", leo.getId()).sucesso());
		String convite = ler(leo).getInviteToken();
		CompanyUser vinculo = cenario.executarBS(UserBS.class).retrieveCompanyUser(leo, a);
		vinculo.setBlocked(true);
		cenario.salvar(vinculo);
		cenario.como(chefe);
		assertRecusada(cenario.executar(CONTROLLER, "resendInvitation", leo.getId()));
		assertRecusada(cenario.executar(CONTROLLER, "save", "Léo", "leo@a.edu.br", 15));
		assertRecusada(cenario.executar(CONTROLLER, "importUsers", new String[] { "Eva", "Léo" },
				new String[] { "eva@a.edu.br", "leo@a.edu.br" }, new Integer[] { 15, 15 }));
		assertEquals(convite, ler(leo).getInviteToken());
	}

	/** Quem errou a senha até ser bloqueado e a redefiniu pelo e-mail entra na hora. */
	@Test
	public void redefinirASenhaLiberaOLogin() throws Exception {
		cenario.fixar(RateLimiter.class, new RateLimiter());
		definirSenha(colaborador, "senha-antiga");
		cenario.em(dominioA).anonimo();
		for (int i = 0; i < 6; i++) {
			cenario.executar(CONTROLLER, "login", colaborador.getEmail(), "errada");
		}
		cenario.anonimo();
		assertFalse(cenario.executar(CONTROLLER, "login", colaborador.getEmail(), "senha-antiga").sucesso());
		cenario.anonimo();
		String pedido = cenario.executarBS(UserBS.class).requestRecover(ler(colaborador)).getRawToken();
		assertTrue(cenario.executar(CONTROLLER, "resetUserPassword", "senha-nova-1", pedido).sucesso());
		cenario.anonimo();
		assertTrue(cenario.executar(CONTROLLER, "login", colaborador.getEmail(), "senha-nova-1").sucesso());
	}

	/** Trocar a senha encerra as sessões, que dizem de quais endereços a pessoa costuma entrar. */
	@Test
	public void quemRedefiniuASenhaNaoFicaDeForaPelosErrosDeOutros() throws Exception {
		cenario.fixar(RateLimiter.class, new RateLimiter());
		cenario.em(dominioA).anonimo();
		for (int i = 0; i < 100; i++) {
			cenario.executar(CONTROLLER, "login", "pessoa" + i + "@a.edu.br", "errada");
		}
		cenario.anonimo();
		String pedido = cenario.executarBS(UserBS.class).requestRecover(ler(colaborador)).getRawToken();
		assertTrue(cenario.executar(CONTROLLER, "resetUserPassword", "senha-nova-1", pedido).sucesso());
		cenario.anonimo();
		assertTrue(cenario.executar(CONTROLLER, "login", colaborador.getEmail(), "senha-nova-1").sucesso());
	}

	@Test
	public void emailsSoSaoIguaisComAsMesmasLetras() {
		assertTrue(UserBS.isSameEmail(" ANA@a.edu.br", "ana@a.edu.br"));
		assertFalse(UserBS.isSameEmail("aná@a.edu.br", "ana@a.edu.br"));
		assertFalse("i sem pingo", UserBS.isSameEmail("m" + (char) 305 + "a@a.edu.br", "mia@a.edu.br"));
	}

	/** Qualquer pessoa pode pôr na própria conta um endereço que não é dela, à espera de um convite. */
	@Test
	public void contaComEmailNaoComprovadoSoEntraNaOutraInstituicaoPeloLinkDoEmail() throws Exception {
		CompanyDomain dominioB = cenario.dominio(b, "b.edu.br");
		definirSenha(colaborador, "senha-atual");
		cenario.em(dominioA).como(colaborador);
		assertTrue(trocarEmail("futuro@b.edu.br", "senha-atual").sucesso());
		assertFalse(ler(colaborador).isEmailVerified());

		cenario.em(dominioB).como(cenario.membro("chefe@b.edu.br", b, AccessLevels.COMPANY_ADMIN));
		assertTrue(cenario.executar(CONTROLLER, "save", "Futuro", "futuro@b.edu.br", 50).sucesso());
		cenario.anonimo();
		Resposta recusa = cenario.executar(CONTROLLER, "login", "futuro@b.edu.br", "senha-atual");
		assertRecusada(recusa);
		assertTrue("Diz como comprovar", recusa.corpo().contains("Esqueceu sua senha?"));
		cenario.como(colaborador);
		assertEquals("A sessão aberta na outra instituição também não vale", 401,
				cenario.executar(CONTROLLER, "listUsers", 1, 10).status());
		cenario.em(dominioA).como(colaborador);
		assertEquals("Na instituição em que já entrou, nada muda", 200,
				cenario.executar(CONTROLLER, "retrieveUserProfile", colaborador.getId()).status());

		cenario.em(dominioB).anonimo();
		String pedido = cenario.executarBS(UserBS.class).requestRecover(ler(colaborador)).getRawToken();
		assertTrue(cenario.executarBS(UserBS.class).resetPassword("senha-de-quem-recebeu", pedido));
		assertTrue(cenario.executar(CONTROLLER, "login", "futuro@b.edu.br", "senha-de-quem-recebeu").sucesso());
		assertTrue(cenario.executarBS(UserBS.class).retrieveCompanyUser(ler(colaborador), b).isConfirmed());
	}

	@Test
	public void contaExcluidaPrecisaComprovarOEmailDeNovo() {
		User antiga = cenario.membro("antiga@a.edu.br", a, AccessLevels.COLABORATOR);
		cenario.como(chefe);
		assertTrue(cenario.executar(CONTROLLER, "removeUser", antiga.getId()).sucesso());
		assertTrue(cenario.executar(CONTROLLER, "save", "Antiga", "antiga@a.edu.br", 15).sucesso());
		assertFalse(ler(antiga).isEmailVerified());
	}

	private void assertDadosOmitidos(Resposta resposta) {
		assertTrue(resposta.toString(), resposta.sucesso());
		assertTrue(resposta.corpo().contains(deFora.getEmail()));
		assertFalse(resposta.corpo(), resposta.corpo().contains(deFora.getCpf()));
		assertFalse(resposta.corpo(), resposta.corpo().contains(deFora.getCellphone()));
	}

	@Test
	public void senhaDefinidaPeloAdministradorDoSistemaValeEmTodasAsInstituicoes() {
		cenario.vincular(deFora, a, AccessLevels.COLABORATOR);
		deFora.setPasswordCompany(a.getId());
		cenario.salvar(deFora);
		cenario.como(raiz);
		assertTrue(cenario.enviarJson(CONTROLLER, "editUser", edicao(deFora, 15, "senha-nova-1")).sucesso());
		assertTrue(ler(deFora).hasOwnPassword());
	}

	@Test
	public void trocarAPropriaSenhaExigeASenhaAtual() {
		definirSenha(colaborador, "senha-atual");
		cenario.como(colaborador);

		String dados = "{\"user\":{\"id\":" + raiz.getId() + ",\"name\":\"Ana\",\"email\":\"ana@a.edu.br\"},"
				+ "\"passwordCurrent\":\"%s\",\"passwordNew\":\"%s\",\"passwordNewTo\":\"%s\"}";
		assertRecusada(cenario.enviarJson(CONTROLLER, "updateProfile", String.format(dados, "errada", "senha-nova", "senha-nova")));
		assertRecusada(cenario.enviarJson(CONTROLLER, "updateProfile", String.format(dados, "senha-atual", "123", "123")));
		assertTrue(cenario.enviarJson(CONTROLLER, "updateProfile", String.format(dados, "senha-atual", "senha-nova", "senha-nova")).sucesso());

		assertEquals("Altera sempre o próprio usuário", raiz.getName(), ler(raiz).getName());
		assertNotNull(cenario.executarBS(UserBS.class).authenticate("ana@a.edu.br", "senha-nova"));
		assertEquals("A sessão atual continua aberta", 200,
				cenario.executar(CONTROLLER, "retrieveUserProfile", colaborador.getId()).status());
	}

	private void definirSenha(User user, String senha) {
		User gravada = ler(user);
		gravada.setPassword(PasswordHasher.hash(senha));
		cenario.dao().persist(gravada);
	}

	private Resposta trocarEmail(String email, String senhaAtual) {
		return cenario.enviarJson(CONTROLLER, "updateProfile", "{\"user\":{\"name\":\"Ana\",\"email\":\"" + email + "\"}"
				+ (senhaAtual == null ? "" : ",\"passwordCurrent\":\"" + senhaAtual + "\"") + "}");
	}

	@Test
	public void trocarOEmailExigeASenhaAtual() {
		definirSenha(colaborador, "senha-atual");
		String pedido = cenario.executarBS(UserBS.class).requestRecover(ler(colaborador)).getRawToken();
		cenario.como(colaborador);
		assertTrue("Os outros dados não exigem a senha", trocarEmail("ANA@a.edu.br", null).sucesso());
		assertRecusada(trocarEmail("outra@a.edu.br", null));
		assertRecusada(trocarEmail("outra@a.edu.br", "errada"));
		assertEquals(200, cenario.executar(CONTROLLER, "canReset", pedido).status());

		assertTrue(trocarEmail("outra@a.edu.br", "senha-atual").sucesso());
		assertEquals("outra@a.edu.br", ler(colaborador).getEmail());
		assertEquals("O link enviado ao e-mail anterior não vale mais", 400,
				cenario.executar(CONTROLLER, "canReset", pedido).status());
		for (int i = 0; i < 5; i++) {
			trocarEmail("mais-uma@a.edu.br", "errada");
		}
		assertRecusada(trocarEmail("mais-uma@a.edu.br", "senha-atual"));
	}

	@Test
	public void emailDeOutraContaEhRecusado() {
		cenario.como(colaborador);
		assertRecusada(cenario.enviarJson(CONTROLLER, "updateProfile",
				"{\"user\":{\"id\":" + chefe.getId() + ",\"name\":\"Ana\",\"email\":\"chefe@a.edu.br\"}}"));
	}

	/** A recusa revela que o e-mail existe, mesmo em outra instituição. */
	@Test
	public void perfilNaoServeParaDescobrirQuemTemCadastro() {
		cenario.como(colaborador);
		String proprio = "{\"user\":{\"name\":\"Ana\",\"email\":\"ana@a.edu.br\"}}";
		String alheio = "{\"user\":{\"name\":\"Ana\",\"email\":\"bia@b.edu.br\"}}";
		for (int i = 0; i < 20; i++) {
			assertTrue("Salvar o perfil não conta", cenario.enviarJson(CONTROLLER, "updateProfile", proprio).sucesso());
		}
		for (int i = 0; i < 10; i++) {
			assertTrue(cenario.enviarJson(CONTROLLER, "updateProfile", alheio).corpo().contains("E-MAIL"));
		}
		for (String pedido : new String[] { alheio, proprio }) {
			Resposta resposta = cenario.enviarJson(CONTROLLER, "updateProfile", pedido);
			assertTrue(resposta.toString(), resposta.corpo().contains("Muitas tentativas"));
		}
		cenario.como(chefe);
		assertTrue(cenario.enviarJson(CONTROLLER, "updateProfile", proprio.replace("ana@", "chefe@")).sucesso());
	}

	@Test
	public void fotoSoAceitaArquivoEnviadoAoSistema() {
		cenario.parametroDeContexto("ARQUIVO_UPLOAD_FORPDI", "/tmp").parametroDeContexto("ARQUIVO_DOWNLOAD_FORPDI", "/upload");
		cenario.como(colaborador);
		for (String url : new String[] { "javascript:alert(1)", "http://invasor/x.png", "/upload/../x", null }) {
			assertRecusada(cenario.executar(CONTROLLER, "updatePictureUser", null, url));
		}
		assertTrue(cenario.executar(CONTROLLER, "updatePictureUser", null, "/upload/abc-1.png").sucesso());
	}

	@Test
	public void perfilAceitaOsDadosPessoaisEnviadosEOsDevolveAoDono() {
		Company instituicao = cenario.instituicao("Perfil");
		User dono = cenario.membro("dono@perfil.edu.br", instituicao, AccessLevels.COLABORATOR);
		definirSenha(dono, "senha-atual");
		cenario.em(cenario.dominio(instituicao, "perfil.edu.br")).como(dono);
		Resposta resposta = cenario.enviarJson(UserController.class, "updateProfile",
				"{\"user\": {\"name\": \"Dono\", \"email\": \"novo@perfil.edu.br\", \"cpf\": \"529.982.247-25\","
						+ " \"cellphone\": \"(35) 99999-0000\", \"phone\": \"(35) 3333-0000\"}, \"passwordCurrent\": \"senha-atual\"}");
		assertTrue(resposta.toString(), resposta.sucesso());
		assertEquals("529.982.247-25", resposta.dados().getAsJsonObject().get("cpf").getAsString());
		User salvo = cenario.dao().exists(dono.getId(), User.class);
		assertEquals("529.982.247-25", salvo.getCpf());
		assertEquals("(35) 99999-0000", salvo.getCellphone());
		assertEquals("novo@perfil.edu.br", salvo.getEmail());
	}

	/** Uma instalação antiga não pode exigir nada de quem a atualiza, mas a senha pública não pode abrir o sistema. */
	@Test
	public void aSenhaPadraoSoServeParaCriarOutra() {
		User raiz = cenario.usuario("raiz@forpdi.org", AccessLevels.SYSTEM_ADMIN);
		raiz.setPassword(PasswordHasher.hash("12345"));
		cenario.salvar(raiz);
		cenario.em(dominioA).anonimo();
		Resposta login = cenario.executar(CONTROLLER, "login", raiz.getEmail(), "12345");
		assertTrue(login.toString(), login.sucesso());
		assertNull("Não entra", cenario.login().getTokenDigest());
		String codigo = login.dados().getAsJsonObject().get("passwordToken").getAsString();
		assertRecusada(cenario.executar(CONTROLLER, "resetUserPassword", "12345", codigo));
		assertTrue(cenario.executar(CONTROLLER, "resetUserPassword", "senha-nova", codigo).sucesso());
		assertRecusada(cenario.executar(CONTROLLER, "login", raiz.getEmail(), "12345"));
		assertTrue(cenario.executar(CONTROLLER, "login", raiz.getEmail(), "senha-nova").sucesso());
		assertNotNull(cenario.login().getTokenDigest());
	}

	/** O código dos convites antigos era previsível e ficava no banco como foi enviado. */
	@Test
	public void quemAbreUmConviteAntigoRecebeOutroNoEmail() throws Exception {
		User nova = cenario.membro("nova@a.edu.br", a, AccessLevels.COLABORATOR);
		nova.setActive(false);
		nova.setInviteToken("codigo-da-versao-antiga");
		cenario.salvar(nova);
		EmailSenderTask fila = cenario.fixar(EmailSenderTask.class, Mockito.mock(EmailSenderTask.class));
		cenario.em(cenario.dominio(cenario.instituicao("Outra"), "outra.edu.br")).anonimo();
		assertTrue(cenario.executar(CONTROLLER, "canRegister", "codigo-da-versao-antiga").corpo().contains("inválida"));
		cenario.em(dominioA);
		bloquear(nova, true);
		assertTrue("Bloqueada", cenario.executar(CONTROLLER, "canRegister", "codigo-da-versao-antiga").corpo().contains("inválida"));
		bloquear(nova, false);
		Mockito.doThrow(new EmailException("sem servidor")).when(fila).sendNow(Mockito.any());
		assertTrue("Sem e-mail, o link antigo não é gasto", cenario.executar(CONTROLLER, "canRegister", "codigo-da-versao-antiga").corpo()
				.contains("não foi possível enviar"));
		String[] durante = new String[1];
		Mockito.doAnswer(envio -> durante[0] = (String) cenario.dao().newCriteria(User.class).add(Restrictions.idEq(nova.getId()))
				.setProjection(Projections.property("inviteToken")).uniqueResult()).when(fila).sendNow(Mockito.any());
		assertTrue(cenario.executar(CONTROLLER, "canRegister", "codigo-da-versao-antiga").corpo().contains("Enviamos um novo link"));
		Mockito.verify(fila, Mockito.times(2)).sendNow(Mockito.any());
		assertNotNull(durante[0]);
		assertNotEquals("O convite é reservado antes do envio", "codigo-da-versao-antiga", durante[0]);
		String resumo = ler(nova).getInviteToken();
		assertTrue("Já trocado", cenario.executar(CONTROLLER, "canRegister", "codigo-da-versao-antiga").corpo().contains("inválida"));
		assertTrue("O resumo guardado não serve de código", cenario.executar(CONTROLLER, "canRegister", resumo).corpo().contains("inválida"));
	}

	@Test
	public void soAPrimeiraDeDuasAberturasTrocaOConviteAntigo() {
		User nova = cenario.membro("nova@a.edu.br", a, AccessLevels.COLABORATOR);
		nova.setInviteToken("codigo-da-versao-antiga");
		cenario.salvar(nova);
		UserBS bs = cenario.em(dominioA).anonimo().executarBS(UserBS.class);
		assertTrue(bs.replaceInvitation(nova, "codigo-da-versao-antiga", "primeiro", new Date()));
		assertFalse(bs.replaceInvitation(nova, "codigo-da-versao-antiga", "segundo", new Date()));
		assertEquals("primeiro", ler(nova).getInviteToken());
	}

	@Test
	public void quemPerdeATrocaDoConviteAntigoNaoEnviaOutroLink() throws Exception {
		User nova = cenario.membro("nova@a.edu.br", a, AccessLevels.COLABORATOR);
		nova.setActive(false);
		nova.setInviteToken("codigo-da-versao-antiga");
		cenario.salvar(nova);
		EmailSenderTask fila = cenario.fixar(EmailSenderTask.class, Mockito.mock(EmailSenderTask.class));
		UserBS bs = Mockito.spy(cenario.em(dominioA).anonimo().executarBS(UserBS.class));
		Mockito.doReturn(false).when(bs).replaceInvitation(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any());
		assertTrue(bs.renewOldInvitation("codigo-da-versao-antiga").contains("Enviamos um novo link"));
		Mockito.verify(fila, Mockito.never()).sendNow(Mockito.any());
		Mockito.doCallRealMethod().when(bs).replaceInvitation(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any());
		assertTrue(bs.renewOldInvitation("codigo-da-versao-antiga").contains("Enviamos um novo link"));
		Mockito.verify(fila, Mockito.times(1)).sendNow(Mockito.any());
	}

	private void bloquear(User pessoa, boolean bloqueada) {
		CompanyUser vinculo = (CompanyUser) cenario.dao().newCriteria(CompanyUser.class).add(Restrictions.eq("user", pessoa)).uniqueResult();
		vinculo.setBlocked(bloqueada);
		cenario.dao().persist(vinculo);
		cenario.novaRequisicao();
	}
}
