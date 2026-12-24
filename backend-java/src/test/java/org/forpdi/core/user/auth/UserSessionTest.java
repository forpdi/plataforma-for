package org.forpdi.core.user.auth;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.forpdi.core.company.Company;
import org.forpdi.core.company.CompanyDomain;
import org.forpdi.core.company.CompanyUser;
import org.forpdi.core.user.User;
import org.forpdi.core.user.UserBS;
import org.forpdi.core.user.UserController;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.core.user.authz.UserPermission;
import org.forpdi.core.user.authz.permission.ManageUsersPermission;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Resposta;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.mockito.Mockito;

public class UserSessionTest {

	@Rule
	public Cenario cenario = new Cenario();

	private Company a;
	private CompanyDomain dominioA;
	private CompanyDomain dominioB;
	private User ana;

	@Before
	public void preparar() {
		a = cenario.instituicao("A");
		dominioA = cenario.dominio(a, "a.edu.br");
		dominioB = cenario.dominio(cenario.instituicao("B"), "b.edu.br");
		ana = cenario.membro("ana@a.edu.br", a, AccessLevels.COMPANY_ADMIN);
	}

	private int abrirUsuario() {
		return cenario.executar(UserController.class, "retrieveUsers", ana.getId()).status();
	}

	@Test
	public void administradorDeUmaInstituicaoNaoAcessaOutraTrocandoOHost() {
		cenario.em(dominioA).como(ana);
		assertEquals(200, abrirUsuario());
		cenario.em(dominioB);
		assertEquals(401, abrirUsuario());
		cenario.em(dominioA);
		assertEquals("A sessão continua válida na instituição de origem", 200, abrirUsuario());
	}

	@Test
	public void bloqueioTemEfeitoNaSessaoAberta() {
		cenario.em(dominioA).como(ana);
		CompanyUser vinculo = cenario.executarBS(UserBS.class).retrieveCompanyUser(ana, a);
		vinculo.setBlocked(true);
		cenario.dao().persist(vinculo);
		assertEquals(401, abrirUsuario());
	}

	@Test
	public void permissaoRevogadaTemEfeitoNaSessaoAberta() {
		User bia = cenario.membro("bia@a.edu.br", a, AccessLevels.COLABORATOR);
		cenario.conceder(bia, a, ManageUsersPermission.class);
		cenario.em(dominioA).como(bia);
		assertEquals(200, abrirUsuario());

		UserPermission permissao = cenario.executarBS(UserBS.class).retrievePermissions(bia).get(0);
		permissao.setRevoked(true);
		cenario.dao().persist(permissao);
		assertEquals(401, abrirUsuario());
	}

	@Test
	public void nivelGlobalSoValeParaOAdministradorDoSistema() {
		User antigo = cenario.usuario("antigo@a.edu.br", AccessLevels.COMPANY_ADMIN);
		cenario.em(dominioB).como(antigo);
		assertEquals("Sem vínculo com a instituição", 401, abrirUsuario());

		cenario.vincular(antigo, a, AccessLevels.COLABORATOR);
		cenario.em(dominioA).como(antigo);
		assertEquals("Vale o nível do vínculo", 401, abrirUsuario());
	}

	@Test
	public void vinculoNaoConcedeNivelDeAdministradorDoSistema() {
		User bia = cenario.membro("bia@a.edu.br", a, AccessLevels.SYSTEM_ADMIN);
		cenario.em(dominioA);
		assertEquals(AccessLevels.COMPANY_ADMIN.getLevel(),
				cenario.executarBS(UserBS.class).retrieveAccessLevel(bia));
	}

	@Test
	public void loginTrocaOIdDaSessaoELogoutRevogaOToken() {
		User gravada = cenario.dao().exists(ana.getId(), User.class);
		gravada.setPassword(PasswordHasher.hash("senha-forte"));
		cenario.dao().persist(gravada);

		cenario.em(dominioA).anonimo();
		Resposta resposta = cenario.executar(UserController.class, "login", "ana@a.edu.br", "senha-forte");
		assertTrue(resposta.toString(), resposta.sucesso());
		Mockito.verify(cenario.request()).changeSessionId();
		String token = resposta.dados().getAsJsonObject().get("token").getAsString();
		assertEquals(cenario.login().getTokenDigest(), SecureTokens.digest(token));
		assertEquals(200, abrirUsuario());

		assertTrue(cenario.executar(UserController.class, "logoutAjax").sucesso());
		assertNull(cenario.executarBS(UserBS.class).retrieveValidToken(SecureTokens.digest(token)));
		assertEquals(401, abrirUsuario());

		cenario.cabecalho("Authorization", token);
		assertEquals(400, cenario.executar(UserController.class, "fetchSession").status());
	}
}
