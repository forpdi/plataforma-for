package org.forpdi.core.user.auth;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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
		cenario.fixar(RateLimiter.class, new RateLimiter());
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

	private void entrar() {
		User gravada = cenario.dao().exists(ana.getId(), User.class);
		gravada.setPassword(PasswordHasher.hash("senha-forte"));
		cenario.dao().persist(gravada);
		cenario.em(dominioA).anonimo();
		Resposta resposta = cenario.executar(UserController.class, "login", "ana@a.edu.br", "senha-forte");
		assertTrue(resposta.toString(), resposta.sucesso());
		assertFalse("O token não aparece na resposta", resposta.dados().getAsJsonObject().has("token"));
	}

	@Test
	public void loginTrocaOIdDaSessaoELogoutRevogaOToken() {
		entrar();
		Mockito.verify(cenario.request()).changeSessionId();
		String resumo = cenario.login().getTokenDigest();
		assertEquals(200, abrirUsuario());

		assertTrue(cenario.executar(UserController.class, "logoutAjax").sucesso());
		assertTrue(cenario.atributosDoCookie(), cenario.atributosDoCookie().contains("Max-Age=0"));
		assertNull(cenario.executarBS(UserBS.class).retrieveValidToken(resumo));
		assertEquals(401, abrirUsuario());
	}

	@Test
	public void logoutDepoisDeASessaoExpirarTambemRevogaOToken() {
		entrar();
		String resumo = cenario.login().getTokenDigest();
		cenario.sessaoExpirada();
		assertTrue(cenario.executar(UserController.class, "logoutAjax").sucesso());
		assertNull(cenario.executarBS(UserBS.class).retrieveValidToken(resumo));
	}

	@Test
	public void cookieDeAcessoEhProtegidoERestauraASessao() {
		cenario.porHttps(true);
		entrar();
		for (String atributo : new String[] { "; HttpOnly", "; Secure", "; Path=/plataforma-for" }) {
			assertTrue(cenario.atributosDoCookie(), cenario.atributosDoCookie().contains(atributo));
		}
		String resumo = cenario.login().getTokenDigest();

		cenario.sessaoExpirada();
		assertEquals(200, abrirUsuario());
		Mockito.verify(cenario.request()).changeSessionId();
		assertEquals(resumo, cenario.login().getTokenDigest());

		cenario.sessaoExpirada().em(dominioB);
		assertEquals("O cookie não vale em outra instituição", 401, abrirUsuario());

		cenario.anonimo().em(dominioA);
		assertEquals(400, cenario.executar(UserController.class, "fetchSession").status());
	}

	/** Uma instalação sem HTTPS precisa continuar aceitando o login. */
	@Test
	public void cookieSoExigeHttpsDeQuemAcessaPorEle() {
		for (String[] caso : new String[][] { { null, "true", "true" }, { null, "false", "false" }, { "false", "true", "false" }, { "true", "false", "true" } }) {
			if (caso[0] != null) {
				System.setProperty("session.cookie.secure", caso[0]);
			}
			try {
				cenario.porHttps(Boolean.parseBoolean(caso[1]));
				entrar();
				assertEquals(String.join(",", String.valueOf(caso[0]), caso[1]), Boolean.valueOf(caso[2]), cenario.atributosDoCookie().contains("; Secure"));
			} finally {
				System.clearProperty("session.cookie.secure");
			}
		}
	}
}
