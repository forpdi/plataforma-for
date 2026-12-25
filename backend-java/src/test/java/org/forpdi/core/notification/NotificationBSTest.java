package org.forpdi.core.notification;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.forpdi.core.company.Company;
import org.forpdi.core.company.CompanyUser;
import org.forpdi.core.jobs.EmailSenderTask;
import org.forpdi.core.jobs.NotificationEmail;
import org.forpdi.core.user.User;
import org.forpdi.core.user.UserBS;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Resposta;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

public class NotificationBSTest {

	private static final String HTML = "Plano <img src=x>";

	@Rule
	public Cenario cenario = new Cenario();

	private EmailSenderTask fila;
	private Company a;
	private User ana;
	private User leo;
	private User bia;

	@Before
	public void preparar() {
		fila = cenario.fixar(EmailSenderTask.class, Mockito.mock(EmailSenderTask.class));
		a = cenario.instituicao("A");
		cenario.em(cenario.dominio(a, "a.edu.br"));
		ana = cenario.membro("ana@a.edu.br", a, AccessLevels.COLABORATOR);
		leo = cenario.membro("leo@a.edu.br", a, AccessLevels.COLABORATOR);
		bia = cenario.membro("bia@b.edu.br", cenario.instituicao("B"), AccessLevels.COLABORATOR);
	}

	private String corpoDoEmail() {
		ArgumentCaptor<NotificationEmail> email = ArgumentCaptor.forClass(NotificationEmail.class);
		Mockito.verify(fila).add(email.capture());
		return email.getValue().getBody();
	}

	@Test
	public void textoDigitadoNaoViraHtmlEmNenhumaNotificacao() throws Exception {
		for (NotificationType tipo : NotificationType.values()) {
			Notification notificacao = new Notification();
			cenario.executarBS(NotificationBS.class).setDescriptionForNotification(notificacao, tipo, HTML, HTML);
			assertFalse(tipo + ": " + notificacao.getDescription(), notificacao.getDescription().contains("<img"));
		}
		cenario.executarBS(NotificationBS.class).sendNotificationEmail(NotificationType.PLAN_MACRO_CREATED, HTML, "", leo,
				null);
		assertTrue(corpoDoEmail().contains("Plano &lt;img src=x&gt;"));
	}

	@Test
	public void todoAvisoPorEmailTemAssunto() throws Exception {
		for (NotificationType tipo : NotificationType.values()) {
			if (tipo == NotificationType.SEND_MESSAGE) {
				continue; // o assunto é de quem escreve
			}
			Mockito.clearInvocations(fila);
			cenario.executarBS(NotificationBS.class).sendNotificationEmail(tipo, "texto", "", leo, null);
			ArgumentCaptor<NotificationEmail> email = ArgumentCaptor.forClass(NotificationEmail.class);
			Mockito.verify(fila).add(email.capture());
			assertFalse(tipo.name(), email.getValue().getSubject().isEmpty());
		}
	}

	@Test
	public void mensagemEntreUsuariosEhEnviadaComoTexto() {
		cenario.como(ana);
		Resposta resposta = cenario.executar(NotificationController.class, "sendMessage", "Assunto", "Oi\n" + HTML,
				leo.getId());
		assertTrue(resposta.toString(), resposta.sucesso());
		assertTrue(corpoDoEmail().contains("Oi<br/>Plano &lt;img src=x&gt;"));
	}

	@Test
	public void enderecoDoAvisoNaoSaiDoLink() throws Exception {
		cenario.executarBS(NotificationBS.class).sendNotificationEmail(NotificationType.GOAL_CLOSED, "Meta", "", leo,
				"https://a.edu.br/#/'><b>outro</b>");
		assertFalse(corpoDoEmail().contains("<b>outro</b>"));
	}

	private Notification ultima() {
		cenario.novaRequisicao();
		return (Notification) cenario.dao().newCriteria(Notification.class).setMaxResults(1)
				.addOrder(org.hibernate.criterion.Order.desc("id")).uniqueResult();
	}

	@Test
	public void mensagemApareceComoTextoNaLista() {
		cenario.como(ana);
		assertTrue(cenario.executar(NotificationController.class, "sendMessage", HTML, HTML, leo.getId()).sucesso());
		assertEquals("<b>Mensagem de " + ana.getName() + ".</b> Plano &lt;img src=x&gt;: Plano &lt;img src=x&gt;",
				ultima().getDescription());
	}

	@Test
	public void mensagemNaoSaiParaOutraInstituicao() {
		cenario.como(ana);
		assertEquals(400,
				cenario.executar(NotificationController.class, "sendMessage", "Assunto", "Oi", bia.getId()).status());
		Mockito.verifyNoInteractions(fila);
	}

	/** Quem responde por um nível não pode ser removido da instituição, só bloqueado. */
	@Test
	public void quemFoiBloqueadoNaoRecebeOsAvisos() throws Exception {
		CompanyUser vinculo = cenario.executarBS(UserBS.class).retrieveCompanyUser(leo, a);
		vinculo.setBlocked(true);
		cenario.salvar(vinculo);
		for (NotificationType tipo : new NotificationType[] { NotificationType.LATE_GOAL, NotificationType.FORRISCO_RISK_CLOSE_TO_MATURITY }) {
			cenario.executarBS(NotificationBS.class).sendNotificationEmail(tipo, "Meta", "", leo, null);
		}
		Mockito.verify(fila, Mockito.never()).add(Mockito.any());
		// A senha é da conta, que pode ser de outra instituição também.
		cenario.executarBS(NotificationBS.class).sendNotificationEmail(NotificationType.RECOVER_PASSWORD, "link", "", leo, null);
		Mockito.verify(fila).add(Mockito.any());
	}

	@Test
	public void oAssuntoDoRiscoProximoAVencerNaoDizQueEleVenceu() throws Exception {
		cenario.executarBS(NotificationBS.class).sendNotificationEmail(NotificationType.FORRISCO_RISK_CLOSE_TO_MATURITY, "Risco", "", leo, null);
		ArgumentCaptor<NotificationEmail> email = ArgumentCaptor.forClass(NotificationEmail.class);
		Mockito.verify(fila).add(email.capture());
		assertEquals("ForRisco - O monitoramento de um risco está próximo do vencimento", email.getValue().getSubject());
	}
}
