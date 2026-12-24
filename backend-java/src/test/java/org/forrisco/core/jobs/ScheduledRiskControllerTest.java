package org.forrisco.core.jobs;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Date;
import java.util.Set;
import java.util.TreeSet;

import org.forpdi.core.company.Company;
import org.forpdi.core.company.CompanyDomain;
import org.forpdi.core.jobs.EmailSenderTask;
import org.forpdi.core.jobs.InternalTaskKey;
import org.forpdi.core.jobs.InternalTaskKeyDeTeste;
import org.forpdi.core.jobs.NotificationEmail;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.forpdi.testes.Resposta;
import org.forrisco.risk.CloseToMaturityPeriod;
import org.forrisco.risk.Risk;
import org.junit.Rule;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

public class ScheduledRiskControllerTest {

	private static final long MINUTO = 60 * 1000;
	private static final long DIA = 24 * 60 * MINUTO;

	@Rule
	public Cenario cenario = new Cenario();

	@Test
	public void avisaApenasPessoasDaInstituicaoDoRisco() {
		EmailSenderTask fila = cenario.fixar(EmailSenderTask.class, Mockito.mock(EmailSenderTask.class));
		Company a = cenario.instituicao("A");
		Company b = cenario.instituicao("B");
		CompanyDomain dominioA = cenario.dominio(a, "a.edu.br");
		User ana = cenario.membro("responsavel@a.edu.br", a, AccessLevels.COLABORATOR);
		cenario.membro("admin@a.edu.br", a, AccessLevels.COMPANY_ADMIN);
		User bia = cenario.membro("admin@b.edu.br", b, AccessLevels.COMPANY_ADMIN);
		User global = cenario.usuario("nivel50@outra.edu.br", AccessLevels.COMPANY_ADMIN);
		assertEquals(AccessLevels.COMPANY_ADMIN.getLevel(), global.getAccessLevel());

		Date inicio = new Date(System.currentTimeMillis() - 30 * MINUTO
				- (long) ((30 - CloseToMaturityPeriod.MENSAL.getValue()) * DIA));
		User exMembro = cenario.usuario("saiu@a.edu.br", AccessLevels.NONE);
		riscoSemMonitoramento(new Massa(cenario, a, exMembro), inicio); // o primeiro da lista
		riscoSemMonitoramento(new Massa(cenario, a, ana), inicio);
		riscoSemMonitoramento(new Massa(cenario, b, bia), inicio);

		cenario.em(dominioA).cabecalho(InternalTaskKey.HEADER, InternalTaskKeyDeTeste.valor());
		Resposta resposta = cenario.executar(ScheduledRiskController.class, "inspectRisksMaturity");
		assertTrue(resposta.toString(), resposta.sucesso());

		ArgumentCaptor<NotificationEmail> emails = ArgumentCaptor.forClass(NotificationEmail.class);
		Mockito.verify(fila, Mockito.atLeast(0)).add(emails.capture());
		Set<String> destinatarios = new TreeSet<>();
		for (NotificationEmail email : emails.getAllValues()) {
			destinatarios.add(email.getEmail());
		}
		assertEquals(new TreeSet<>(Arrays.asList("admin@a.edu.br", "responsavel@a.edu.br")), destinatarios);
	}

	private void riscoSemMonitoramento(Massa massa, Date inicio) {
		massa.com("Risk.begin", inicio).com("Risk.periodicity", "Mensal").um(Risk.class);
	}
}
