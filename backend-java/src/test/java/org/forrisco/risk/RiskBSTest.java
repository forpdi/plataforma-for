package org.forrisco.risk;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import org.forpdi.core.jobs.EmailSenderTask;
import org.forpdi.core.jobs.NotificationEmail;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import br.com.caelum.vraptor.boilerplate.bean.PaginatedList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;

import org.forpdi.core.company.Company;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.forpdi.testes.Resposta;
import org.junit.Rule;
import org.junit.Test;

public class RiskBSTest {

	private static final long HORA = 1000 * 60 * 60;

	@Rule
	public Cenario cenario = new Cenario();

	private static int situacao(String periodicidade, long horas) {
		return RiskBS.riskState(periodicidade, new Date(System.currentTimeMillis() - horas * HORA));
	}

	/** Dias do período e quantos dias antes do fim o risco passa a "próximo de vencer". */
	@Test
	public void situacaoAcompanhaOFimDoPeriodo() {
		Object[][] periodos = { { "Semanal", 7, 2 }, { "Quinzenal", 15, 7 }, { "Mensal", 30, 7 }, { "Bimestral", 60, 21 },
				{ "Trimestral", 90, 21 }, { "Semestral", 180, 30 }, { "Anual", 360, 30 } };
		for (Object[] periodo : periodos) {
			String nome = (String) periodo[0];
			long fim = 24L * (Integer) periodo[1];
			long aviso = fim - 24L * (Integer) periodo[2];
			assertEquals(nome + " em dia", 0, situacao(nome, aviso - 1));
			assertEquals(nome + " próximo de vencer", 1, situacao(nome, aviso + 1));
			assertEquals(nome + " próximo de vencer", 1, situacao(nome, fim - 1));
			assertEquals(nome + " vencido", 2, situacao(nome, fim + 1));
		}
		assertEquals(0, situacao("Diária", 16));
		assertEquals(1, situacao("Diária", 18));
		assertEquals(2, situacao("Diária", 25));
	}

	@Test
	public void incidentesSaoContadosSoNaInstituicao() {
		Company a = cenario.instituicao("A");
		Company b = cenario.instituicao("B");
		cenario.em(cenario.dominio(a, "a.edu.br"));
		User ana = cenario.membro("ana@a.edu.br", a, AccessLevels.COLABORATOR);
		Massa deA = new Massa(cenario, a, ana);
		Long incidente = deA.um(Incident.class).getId();
		Incident excluido = deA.novo(Incident.class);
		excluido.setDeleted(true);
		cenario.salvar(excluido);
		Long deB = new Massa(cenario, b, cenario.membro("bia@b.edu.br", b, AccessLevels.COLABORATOR)).um(Incident.class).getId();
		cenario.como(ana);
		assertIncidentes(1, Arrays.asList(incidente, excluido.getId(), deB), 1);
		assertIncidentes(0, Arrays.asList(deB), 2);
		assertIncidentes(0, Collections.emptyList(), 1);
	}

	private void assertIncidentes(int total, List<Long> ids, int pagina) {
		Resposta resposta = cenario.executar(RiskController.class, "listIncidentsPaginated", ids, pagina, 5);
		assertTrue(resposta.toString(), resposta.sucesso());
		assertEquals(resposta.toString(), total, resposta.json().get("total").getAsInt());
		assertEquals(resposta.toString(), total, resposta.json().getAsJsonArray("data").size());
	}

	/** As telas de monitoramento, incidente, contingência e prevenção enviam o texto vazio como nulo. */
	@Test
	public void textoEmBrancoTemUmaMensagemClara() throws Exception {
		Company a = cenario.instituicao("A");
		User gerente = cenario.membro("gerente@a.edu.br", a, AccessLevels.MANAGER);
		cenario.em(cenario.dominio(a, "a.edu.br")).como(gerente);
		Massa massa = new Massa(cenario, a, gerente);
		massa.um(RiskLevel.class);
		Contingency contingencia = massa.novo(Contingency.class);
		contingencia.setAction(null);
		Incident incidente = massa.novo(Incident.class);
		incidente.setType(1);
		incidente.setDescription(null);
		for (Object registro : new Object[] { contingencia, incidente }) {
			Resposta recusa = cenario.executar(RiskController.class.getMethod("save", registro.getClass()), registro);
			assertEquals(400, recusa.status());
			assertTrue(recusa.toString(), recusa.corpo().contains("campo obrigatório em branco"));
			cenario.novaRequisicao();
		}
	}

	/** A tela manda só o id da pessoa. */
	@Test
	public void responsavelPeloRiscoRecebeOEmail() throws Exception {
		EmailSenderTask fila = cenario.fixar(EmailSenderTask.class, Mockito.mock(EmailSenderTask.class));
		Company a = cenario.instituicao("A");
		cenario.em(cenario.dominio(a, "a.edu.br"));
		User gerente = cenario.membro("gerente@a.edu.br", a, AccessLevels.MANAGER);
		User ana = cenario.membro("ana@a.edu.br", a, AccessLevels.COLABORATOR);
		Massa massa = new Massa(cenario, a, gerente);
		massa.um(RiskLevel.class);
		Risk risco = massa.novo(Risk.class);
		User somenteOId = new User();
		somenteOId.setId(ana.getId());
		risco.setUser(somenteOId);
		risco.setActivities(new PaginatedList<>(new ArrayList<>(), 0L));
		risco.setProcesses(new PaginatedList<>(new ArrayList<>(), 0L));
		risco.setStrategies(new PaginatedList<>(new ArrayList<>(), 0L));
		cenario.como(gerente);
		Resposta resposta = cenario.executar(RiskController.class.getMethod("save", Risk.class), risco);
		assertTrue(resposta.toString(), resposta.sucesso());
		ArgumentCaptor<NotificationEmail> email = ArgumentCaptor.forClass(NotificationEmail.class);
		Mockito.verify(fila).add(email.capture());
		assertEquals("ana@a.edu.br", email.getValue().getEmail());
	}
}
