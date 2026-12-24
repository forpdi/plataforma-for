package org.forpdi.system.factory;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.forpdi.core.user.User;
import org.forpdi.core.user.auth.PasswordHasher;
import org.forpdi.core.user.auth.UserAccessToken;
import org.forpdi.core.user.UserBS;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.testes.Cenario;
import org.hibernate.criterion.Restrictions;
import org.junit.After;
import org.junit.Rule;
import org.junit.Test;

import br.com.caelum.vraptor.boilerplate.util.CryptManager;

public class InitialAccountsTest {

	@Rule
	public Cenario cenario = new Cenario();

	@After
	public void limpar() {
		System.clearProperty(InitialAccounts.PASSWORD_CONFIG);
	}

	private void iniciar() {
		cenario.novaRequisicao();
		new InitialAccounts(cenario.dao()).setup();
		cenario.novaRequisicao();
	}

	private User buscar(String email) {
		return (User) cenario.dao().newCriteria(User.class).add(Restrictions.eq("email", email)).uniqueResult();
	}

	@Test
	public void criaSoOAdministradorComASenhaConfigurada() {
		System.setProperty(InitialAccounts.PASSWORD_CONFIG, "senha-do-ambiente");
		iniciar();
		User admin = buscar(InitialAccounts.ADMIN_EMAIL);
		assertTrue(PasswordHasher.matches("senha-do-ambiente", admin.getPassword()));
		assertEquals(AccessLevels.SYSTEM_ADMIN.getLevel(), admin.getAccessLevel());
		assertEquals(1, cenario.dao().newCriteria(User.class).list().size());

		System.setProperty(InitialAccounts.PASSWORD_CONFIG, "outra-senha");
		iniciar();
		assertTrue("Não troca a senha em uso",
				PasswordHasher.matches("senha-do-ambiente", buscar(InitialAccounts.ADMIN_EMAIL).getPassword()));
	}

	@Test
	public void semConfiguracaoOuComASenhaPublicaGeraUmaSenhaAleatoria() {
		System.setProperty(InitialAccounts.PASSWORD_CONFIG, "12345");
		iniciar();
		User admin = buscar(InitialAccounts.ADMIN_EMAIL);
		assertNotNull(admin.getPassword());
		assertFalse(PasswordHasher.matches("12345", admin.getPassword()));
	}

	@Test
	public void trocaASenhaPublicadaEmInstalacoesAntigas() {
		User admin = cenario.usuario(InitialAccounts.ADMIN_EMAIL, AccessLevels.SYSTEM_ADMIN);
		admin.setPassword(CryptManager.passwordHash("12345"));
		cenario.dao().persist(admin);
		User antigo = cenario.usuario("gustavo@forpdi.org", AccessLevels.COMPANY_ADMIN);
		antigo.setPassword(CryptManager.passwordHash("12345"));
		cenario.dao().persist(antigo);
		User trocou = cenario.usuario("everton@forpdi.org", AccessLevels.COMPANY_ADMIN);
		trocou.setPassword(PasswordHasher.hash("senha-pessoal"));
		cenario.dao().persist(trocou);
		UserAccessToken token = cenario.executarBS(UserBS.class).createToken(admin);

		iniciar();

		assertFalse(PasswordHasher.matches("12345", buscar(InitialAccounts.ADMIN_EMAIL).getPassword()));
		assertNull("Encerra as sessões abertas", cenario.dao().exists(token.getToken(), UserAccessToken.class));
		assertNull(buscar("gustavo@forpdi.org").getPassword());
		assertEquals(0, buscar("gustavo@forpdi.org").getAccessLevel());
		assertTrue("Quem já trocou a senha mantém o acesso",
				PasswordHasher.matches("senha-pessoal", buscar("everton@forpdi.org").getPassword()));
	}
}
