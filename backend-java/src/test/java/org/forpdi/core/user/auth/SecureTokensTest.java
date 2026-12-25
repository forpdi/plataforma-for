package org.forpdi.core.user.auth;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Date;

import org.forpdi.core.company.Company;
import org.forpdi.core.notification.NotificationBS;
import org.forpdi.core.user.User;
import org.forpdi.core.user.UserBS;
import org.forpdi.core.user.UserController;
import org.forpdi.core.user.UserRecoverRequest;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Resposta;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

public class SecureTokensTest {

	@Rule
	public Cenario cenario = new Cenario();

	private Company company;
	private User ana;
	private NotificationBS notificacoes;

	@Before
	public void preparar() {
		notificacoes = cenario.fixar(NotificationBS.class, Mockito.mock(NotificationBS.class));
		company = cenario.instituicao("A");
		cenario.em(cenario.dominio(company, "a.edu.br"));
		ana = cenario.membro("ana@a.edu.br", company, AccessLevels.COLABORATOR);
	}

	private UserBS bs() {
		return cenario.executarBS(UserBS.class);
	}

	@Test
	public void geraTokensAleatoriosDe256Bits() {
		String token = SecureTokens.generate();
		assertEquals(64, token.length());
		assertNotEquals(token, SecureTokens.generate());
	}

	@Test
	public void bancoGuardaSoOResumoDoTokenDeAcesso() {
		UserAccessToken token = bs().createToken(ana);
		assertEquals(SecureTokens.digest(token.getRawToken()), token.getToken());
		assertNull("O token em claro não serve como identificador", bs().retrieveValidToken(token.getRawToken()));
		assertNotNull(bs().retrieveValidToken(token.getToken()));
	}

	@Test
	public void tokenVencidoOuDeUsuarioExcluidoNaoVale() {
		UserAccessToken token = bs().createToken(ana);
		UserAccessToken gravado = cenario.dao().exists(token.getToken(), UserAccessToken.class);
		gravado.setExpiration(new Date(System.currentTimeMillis() - 1000));
		cenario.dao().persist(gravado);
		assertNull(bs().retrieveValidToken(token.getToken()));

		UserAccessToken outro = bs().createToken(ana);
		User usuario = cenario.dao().exists(ana.getId(), User.class);
		usuario.setDeleted(true);
		cenario.dao().persist(usuario);
		assertNull(bs().retrieveValidToken(outro.getToken()));
	}

	private Date fimDaSessao(UserAccessToken token) {
		cenario.novaRequisicao();
		return cenario.dao().exists(token.getToken(), UserAccessToken.class).getExpiration();
	}

	/** O H2 não arredonda a hora como o MySQL das versões anteriores, que podia passá-la para o segundo seguinte. */
	@Test
	public void sessaoEncerradaNaoVoltaAValer() {
		UserAccessToken token = bs().createToken(ana);
		bs().revokeToken(token.getToken());
		Date fim = fimDaSessao(token);
		assertTrue("Sobra para o arredondamento", fim.getTime() <= System.currentTimeMillis() - 1000);
		bs().revokeToken(token.getToken());
		assertEquals("Sair de novo não muda uma sessão já encerrada", fim, fimDaSessao(token));
		assertNull(bs().retrieveValidToken(token.getToken()));
	}

	@Test
	public void trocarASenhaEncerraAsSessoesEOsPedidosDeRecuperacao() {
		UserAccessToken token = bs().createToken(ana);
		UserRecoverRequest usado = bs().requestRecover(ana);
		UserRecoverRequest pendente = bs().requestRecover(ana);
		assertNotNull(bs().retrieveRecoverRequest(pendente.getRawToken()));

		assertTrue(bs().resetPassword("nova-senha", usado.getRawToken()));

		assertTrue("Sobra para o arredondamento", fimDaSessao(token).getTime() <= System.currentTimeMillis() - 1000);
		assertNull(bs().retrieveValidToken(token.getToken()));
		assertNull(bs().retrieveRecoverRequest(pendente.getRawToken()));
		assertFalse("O pedido só pode ser usado uma vez", bs().resetPassword("outra-senha", usado.getRawToken()));
		assertNotNull(bs().authenticate("ana@a.edu.br", "nova-senha"));
	}

	@Test
	public void conviteNaoDevolveOTokenNaResposta() throws Exception {
		Resposta resposta = cenario.como(cenario.membro("chefe@a.edu.br", company, AccessLevels.COMPANY_ADMIN))
				.executar(UserController.class, "save", "Nova", "nova@a.edu.br", 15);
		assertTrue(resposta.toString(), resposta.sucesso());
		assertFalse(resposta.corpo(), resposta.corpo().contains("inviteToken"));

		ArgumentCaptor<String> url = ArgumentCaptor.forClass(String.class);
		Mockito.verify(notificacoes).sendNotificationEmail(Mockito.any(), url.capture(), Mockito.any(), Mockito.any(),
				Mockito.isNull());
		String token = url.getValue().substring(url.getValue().lastIndexOf('/') + 1);
		assertNotNull(bs().existsByInviteToken(token));

		User convidada = bs().existsByInviteToken(token);
		convidada.setInviteExpiration(new Date(System.currentTimeMillis() - 1000));
		cenario.dao().persist(convidada);
		assertNull("Convite vencido", bs().existsByInviteToken(token));
	}
}
