package org.forpdi.core.user;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.forpdi.core.company.Company;
import org.forpdi.core.notification.NotificationBS;
import org.forpdi.core.notification.NotificationType;
import org.forpdi.core.user.auth.PasswordHasher;
import org.forpdi.core.user.auth.RateLimiter;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Resposta;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

/** Login e recuperação de senha, abertos a quem não está autenticado. */
public class AcessoPublicoTest {

	private static final Class<UserController> CONTROLLER = UserController.class;

	@Rule
	public Cenario cenario = new Cenario();

	private NotificationBS notificacoes;

	@Before
	public void preparar() {
		notificacoes = cenario.fixar(NotificationBS.class, Mockito.mock(NotificationBS.class));
		cenario.fixar(RateLimiter.class, new RateLimiter());
		Company a = cenario.instituicao("A");
		cenario.em(cenario.dominio(a, "a.edu.br"));
		User ana = cenario.membro("ana@a.edu.br", a, AccessLevels.COLABORATOR);
		ana.setPassword(PasswordHasher.hash("senha-da-ana"));
		cenario.dao().persist(ana);
	}

	private Resposta login(String email, String senha) {
		return cenario.anonimo().executar(CONTROLLER, "login", email, senha);
	}

	@Test
	public void respostaNaoRevelaSeOEmailExiste() {
		assertEquals(login("ninguem@a.edu.br", "x").corpo(), login("ana@a.edu.br", "x").corpo());
		assertEquals(cenario.executar(CONTROLLER, "requestRecover", "ninguem@a.edu.br").corpo(),
				cenario.executar(CONTROLLER, "requestRecover", "ana@a.edu.br").corpo());
	}

	@Test
	public void bloqueiaForcaBrutaSemTravarAContaParaOutrosIps() {
		for (int i = 0; i < 5; i++) {
			assertFalse(login("ana@a.edu.br", "chute-" + i).sucesso());
		}
		assertFalse("Bloqueado mesmo com a senha certa", login("ANA@a.edu.br".toLowerCase(), "senha-da-ana").sucesso());
		cenario.ip("10.0.0.2");
		assertTrue(login("ana@a.edu.br", "senha-da-ana").sucesso());
	}

	@Test
	public void tentativasDeTerceirosNaoBloqueiamQuemJaUsaAConta() {
		assertTrue(login("ana@a.edu.br", "senha-da-ana").sucesso());
		assertTrue(cenario.executar(CONTROLLER, "logoutAjax").sucesso());
		for (int i = 0; i < 60; i++) {
			cenario.ip("10.0.1." + i);
			assertFalse(login("ana@a.edu.br", "chute").sucesso());
		}
		cenario.ip("10.0.2.1");
		assertFalse("O limite da conta continua valendo para endereços novos",
				login("ana@a.edu.br", "senha-da-ana").sucesso());
		cenario.ip("10.0.0.1");
		assertTrue(login("ana@a.edu.br", "senha-da-ana").sucesso());
	}

	@Test
	public void linkDeRecuperacaoIgnoraOCabecalhoDaRequisicao() throws Exception {
		assertTrue(cenario.executar(CONTROLLER, "requestRecover", "ana@a.edu.br").sucesso());
		ArgumentCaptor<String> url = ArgumentCaptor.forClass(String.class);
		Mockito.verify(notificacoes).sendNotificationEmail(Mockito.eq(NotificationType.RECOVER_PASSWORD), url.capture(),
				Mockito.any(), Mockito.any(), Mockito.isNull());
		assertTrue(url.getValue(), url.getValue().matches("https://a[.]edu[.]br/#/reset-password/[0-9a-f]{64}"));
	}

	@Test
	public void limitaOEnvioDeEmailsDeRecuperacao() throws Exception {
		for (int i = 0; i < 6; i++) {
			assertTrue(cenario.executar(CONTROLLER, "requestRecover", "ana@a.edu.br").sucesso());
		}
		Mockito.verify(notificacoes, Mockito.times(3)).sendNotificationEmail(Mockito.any(), Mockito.any(), Mockito.any(),
				Mockito.any(), Mockito.isNull());
	}
}
