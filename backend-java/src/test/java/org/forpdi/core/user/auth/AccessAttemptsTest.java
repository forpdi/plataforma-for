package org.forpdi.core.user.auth;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Date;
import java.util.concurrent.TimeUnit;

import org.forpdi.core.user.User;
import org.forpdi.core.user.UserBS;
import org.forpdi.core.user.UserRecoverRequest;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.testes.Cenario;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.mockito.Mockito;

public class AccessAttemptsTest {

	private static final char ESPACO_FIXO = (char) 0xA0;
	private static final char ACENTO_COMBINADO = (char) 0x301;
	private static final String[] VARIACOES = { "ANA@A.EDU.BR", "aná@a.edu.br", " ana@a.edu.br",
			"ana@a.edu.br" + ESPACO_FIXO, "a" + ACENTO_COMBINADO + "na@a.edu.br" };

	@Rule
	public Cenario cenario = new Cenario();

	private final RateLimiter limites = new RateLimiter();
	private User ana;

	@Before
	public void preparar() {
		cenario.fixar(RateLimiter.class, limites);
		ana = cenario.usuario("ana@a.edu.br", AccessLevels.NONE);
	}

	private boolean tentar(String email) {
		return cenario.executarBS(AccessAttempts.class).startLogin(email);
	}

	@Test
	public void tentativasSimultaneasTambemContam() {
		int avaliadas = 0;
		for (int i = 0; i < 30; i++) {
			avaliadas += tentar("ana@a.edu.br") ? 1 : 0; // nenhuma terminou ainda
		}
		assertEquals(5, avaliadas);
	}

	@Test
	public void variacoesDoMesmoEmailContamComoUmaConta() {
		for (String email : VARIACOES) {
			assertEquals(email, AccessAttempts.accountKey(null, "ana@a.edu.br"), AccessAttempts.accountKey(null, email));
		}
		assertNotEquals(AccessAttempts.accountKey(null, "ana@a.edu.br"), AccessAttempts.accountKey(null, "bia@a.edu.br"));

		// O banco pode aceitar outras variações: vale o e-mail cadastrado.
		UserBS usuarios = Mockito.mock(UserBS.class);
		Mockito.when(usuarios.existsByEmail(Mockito.any())).thenReturn(ana);
		cenario.fixar(UserBS.class, usuarios);
		for (int i = 0; i < 5; i++) {
			assertTrue(tentar("variacao-" + i));
		}
		assertFalse(tentar("variacao-5"));
		for (int i = 0; i < 3; i++) {
			assertTrue(cenario.executarBS(AccessAttempts.class).startRecovery("variacao-" + i));
		}
		assertFalse(cenario.executarBS(AccessAttempts.class).startRecovery("variacao-3"));
	}

	@Test
	public void ipBloqueadoNaoOcupaMemoriaComNovosEmails() {
		for (int i = 0; i < 100; i++) {
			assertTrue(tentar("pessoa" + i + "@a.edu.br"));
		}
		int ocupado = limites.size();
		for (int i = 100; i < 300; i++) {
			assertFalse(tentar("pessoa" + i + "@a.edu.br"));
		}
		assertEquals(ocupado, limites.size());
	}

	@Test
	public void acertarASenhaDevolveATentativa() {
		for (int i = 0; i < 200; i++) {
			AccessAttempts tentativas = cenario.executarBS(AccessAttempts.class);
			assertTrue("Tentativa " + i, tentativas.startLogin("ana@a.edu.br"));
			tentativas.loginSucceeded(ana);
		}
		assertEquals(0, limites.size());
	}

	@Test
	public void acertarASenhaZeraOsPropriosErros() {
		for (int i = 0; i < 4; i++) {
			assertTrue(tentar("ana@a.edu.br"));
		}
		AccessAttempts tentativas = cenario.executarBS(AccessAttempts.class);
		assertTrue(tentativas.startLogin("ana@a.edu.br"));
		tentativas.loginSucceeded(ana);
		for (int i = 0; i < 5; i++) {
			assertTrue("Erro " + i, tentar("ana@a.edu.br"));
		}
		assertFalse(tentar("ana@a.edu.br"));
	}

	@Test
	public void tentativaRecusadaNaoGastaOLimiteDoEndereco() {
		for (int i = 0; i < 200; i++) {
			tentar("ana@a.edu.br");
		}
		for (int i = 0; i < 95; i++) {
			assertTrue("Pessoa " + i, tentar("pessoa" + i + "@a.edu.br"));
		}
		assertFalse(tentar("outra@a.edu.br"));
	}

	/** Um endereço pode ser de uma instituição inteira, ou alguém pode ter informado o de outra pessoa. */
	@Test
	public void osErrosDeOutrosNaoBloqueiamQuemJaUsaOEndereco() {
		cenario.como(ana);
		cenario.usuario("bia@a.edu.br", AccessLevels.NONE);
		for (int i = 0; i < 100; i++) {
			assertTrue(tentar("pessoa" + i + "@a.edu.br"));
		}
		assertFalse("Nunca entrou por este endereço", tentar("bia@a.edu.br"));
		AccessAttempts tentativas = cenario.executarBS(AccessAttempts.class);
		assertTrue(tentativas.startLogin("ana@a.edu.br"));
		tentativas.loginSucceeded(ana);
		assertFalse("Quem acerta só devolve o que reservou", tentar("bia@a.edu.br"));
		for (int i = 0; i < 5; i++) {
			assertTrue(tentar("ana@a.edu.br"));
		}
		assertFalse("Os próprios erros continuam contando", tentar("ana@a.edu.br"));
	}

	/** Sair no trabalho e entrar em casa não pode fazer a pessoa parecer estranha no trabalho. */
	@Test
	public void entrarDeOutroLugarNaoApagaOsEnderecosAnteriores() {
		UserAccessToken doTrabalho = cenario.ip("10.0.0.1").executarBS(UserBS.class).createToken(ana);
		cenario.executarBS(UserBS.class).revokeToken(doTrabalho.getToken());
		cenario.ip("10.0.0.2").executarBS(UserBS.class).createToken(ana);
		UserBS usuarios = cenario.executarBS(UserBS.class);
		assertTrue(usuarios.hasRecentAccessFrom(ana, "10.0.0.1"));
		assertFalse(usuarios.hasRecentAccessFrom(ana, "10.0.0.3"));
		assertNull("A sessão encerrada não volta a valer", usuarios.retrieveValidToken(doTrabalho.getToken()));

		UserAccessToken antigo = cenario.dao().exists(doTrabalho.getToken(), UserAccessToken.class);
		antigo.setCreation(new Date(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(31)));
		cenario.salvar(antigo);
		cenario.executarBS(UserBS.class).createToken(ana);
		assertNull("Não acumula para sempre", cenario.dao().exists(doTrabalho.getToken(), UserAccessToken.class));
	}

	/** Qualquer pessoa pode pedir a recuperação da senha de outra: só conta quem abriu o link do e-mail. */
	@Test
	public void pedirARecuperacaoNaoTornaOEnderecoConhecido() {
		UserRecoverRequest pedido = cenario.ip("10.0.0.1").executarBS(UserBS.class)
				.requestRecover(cenario.dao().exists(ana.getId(), User.class));
		assertFalse(cenario.executarBS(UserBS.class).hasRecentAccessFrom(ana, "10.0.0.1"));
		assertTrue(cenario.ip("10.0.0.2").executarBS(UserBS.class).resetPassword("senha-nova-1", pedido.getRawToken()));
		UserBS usuarios = cenario.executarBS(UserBS.class);
		assertFalse(usuarios.hasRecentAccessFrom(ana, "10.0.0.1"));
		assertTrue(usuarios.hasRecentAccessFrom(ana, "10.0.0.2"));
	}

	@Test
	public void umEnderecoDeixaDeSerConhecidoDepoisDeTrintaDias() {
		Date antes = new Date(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(31));
		UserAccessToken sessao = cenario.ip("10.0.0.1").executarBS(UserBS.class).createToken(ana);
		sessao.setCreation(antes);
		cenario.salvar(sessao);
		UserRecoverRequest pedido = cenario.executarBS(UserBS.class).requestRecover(cenario.dao().exists(ana.getId(), User.class));
		assertTrue(cenario.ip("10.0.0.2").executarBS(UserBS.class).resetPassword("senha-nova-1", pedido.getRawToken()));
		UserRecoverRequest usado = cenario.dao().exists(pedido.getToken(), UserRecoverRequest.class);
		usado.setRecover(antes);
		cenario.salvar(usado);
		UserBS usuarios = cenario.executarBS(UserBS.class);
		assertFalse("Entrou", usuarios.hasRecentAccessFrom(ana, "10.0.0.1"));
		assertFalse("Redefiniu a senha", usuarios.hasRecentAccessFrom(ana, "10.0.0.2"));
	}

	@Test
	public void trocarASenhaNaoApagaOsEnderecosAnteriores() {
		UserAccessToken doTrabalho = cenario.ip("10.0.0.1").executarBS(UserBS.class).createToken(ana);
		UserBS doOutroLugar = cenario.ip("10.0.0.2").executarBS(UserBS.class);
		doOutroLugar.changePassword("senha-nova-1", cenario.dao().exists(ana.getId(), User.class));
		UserBS usuarios = cenario.executarBS(UserBS.class);
		assertTrue(usuarios.hasRecentAccessFrom(ana, "10.0.0.1"));
		assertNull("As sessões são encerradas", usuarios.retrieveValidToken(doTrabalho.getToken()));
	}

	@Test
	public void quemJaUsaOEnderecoTambemTemUmLimiteEmConjunto() {
		for (int i = 0; i < 100; i++) {
			assertTrue(tentar("pessoa" + i + "@a.edu.br"));
		}
		for (int i = 0; i < 21; i++) {
			cenario.como(cenario.usuario("conhecida" + i + "@a.edu.br", AccessLevels.NONE));
			for (int j = 0; j < 5; j++) {
				assertEquals("Pessoa " + i, i < 20, tentar("conhecida" + i + "@a.edu.br"));
			}
		}
	}
}
