package org.forpdi.core.jobs;

import static org.junit.Assert.assertEquals;

import java.util.Date;
import java.util.Map;
import java.util.TreeMap;

import org.apache.commons.lang3.time.DateUtils;
import org.forpdi.core.company.Company;
import org.forpdi.core.notification.Notification;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.planning.attribute.Attribute;
import org.forpdi.planning.attribute.AttributeInstance;
import org.forpdi.planning.attribute.types.DateField;
import org.forpdi.planning.attribute.types.ResponsibleField;
import org.forpdi.planning.fields.actionplan.ActionPlan;
import org.forpdi.planning.structure.StructureLevel;
import org.forpdi.planning.structure.StructureLevelInstance;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.mockito.Mockito;

public class ScheduledNotificationControllerTest {

	@Rule
	public Cenario cenario = new Cenario();

	private Company a;
	private Massa massa;
	private User chefe;
	private User ana;
	private StructureLevel meta;
	private Attribute responsavelDaMeta;
	private Attribute prazo;
	private StructureLevelInstance indicador;

	@Before
	public void preparar() {
		cenario.fixar(EmailSenderTask.class, Mockito.mock(EmailSenderTask.class));
		a = cenario.instituicao("A");
		cenario.em(cenario.dominio(a, "a.edu.br")).cabecalho(InternalTaskKey.HEADER, InternalTaskKeyDeTeste.valor());
		chefe = cenario.membro("chefe@a.edu.br", a, AccessLevels.MANAGER);
		ana = cenario.membro("ana@a.edu.br", a, AccessLevels.COLABORATOR);
		massa = new Massa(cenario, a, chefe);
		indicador = massa.um(StructureLevelInstance.class);
		responder(indicador, campo(massa.um(StructureLevel.class), ResponsibleField.class.getCanonicalName()), chefe.getId().toString());
		meta = massa.novo(StructureLevel.class);
		meta.setGoal(true);
		cenario.salvar(meta);
		responsavelDaMeta = campo(meta, ResponsibleField.class.getCanonicalName());
		prazo = campo(meta, DateField.class.getCanonicalName());
	}

	private Attribute campo(StructureLevel nivel, String tipo) {
		Attribute campo = massa.novo(Attribute.class);
		campo.setLevel(nivel);
		campo.setType(tipo);
		campo.setFinishDate(tipo.equals(DateField.class.getCanonicalName()));
		return cenario.salvar(campo);
	}

	private void responder(StructureLevelInstance nivel, Attribute campo, String valor) {
		AttributeInstance resposta = massa.novo(AttributeInstance.class);
		resposta.setLevelInstance(nivel);
		resposta.setAttribute(campo);
		resposta.setValue(valor);
		cenario.salvar(resposta);
	}

	private void meta(String nome, Long pai, User responsavel, int dias) {
		meta(nome, pai, responsavel == null ? null : responsavel.getId().toString(), dias);
	}

	private void meta(String nome, Long pai, String responsavel, int dias) {
		StructureLevelInstance nova = massa.novo(StructureLevelInstance.class);
		nova.setName(nome);
		nova.setLevel(meta);
		nova.setParent(pai);
		cenario.salvar(nova);
		if (responsavel != null) {
			responder(nova, responsavelDaMeta, responsavel);
		}
		AttributeInstance fim = massa.novo(AttributeInstance.class);
		fim.setLevelInstance(nova);
		fim.setAttribute(prazo);
		fim.setValueAsDate(DateUtils.addDays(new Date(), dias));
		cenario.salvar(fim);
	}

	/** Quantos avisos no sistema cada pessoa recebeu. */
	private Map<String, Integer> avisos(String inspecao) {
		cenario.executar(ScheduledNotificationController.class, inspecao);
		cenario.novaRequisicao();
		Map<String, Integer> avisos = new TreeMap<>();
		for (Notification aviso : cenario.dao().findByCriteria(cenario.dao().newCriteria(Notification.class), Notification.class)) {
			if (!aviso.isOnlyEmail()) {
				avisos.merge(aviso.getUser().getEmail(), 1, Integer::sum);
			}
		}
		return avisos;
	}

	@Test
	public void umaMetaComProblemaNaoImpedeOAvisoDasDemais() {
		User exMembro = cenario.usuario("saiu@a.edu.br", AccessLevels.NONE);
		meta("sem indicador", null, ana, -1);
		meta("ilegível", indicador.getId(), "?", -1);
		meta("sem responsável", indicador.getId(), (User) null, -1);
		meta("de quem saiu", indicador.getId(), exMembro, -1);
		meta("de quem também chefia", indicador.getId(), chefe, -1);
		meta("atrasada", indicador.getId(), ana, -1);
		meta("perto do prazo", indicador.getId(), ana, 5);
		meta("em dia", indicador.getId(), ana, 30);
		Map<String, Integer> avisos = avisos("inspectGoalsMaturity");
		assertEquals("A atrasada e a que está perto do prazo", Integer.valueOf(2), avisos.get("ana@a.edu.br"));
		assertEquals("Todas, menos a que está em dia, a ilegível e a que não tem indicador", Integer.valueOf(5), avisos.get("chefe@a.edu.br"));
		assertEquals(2, avisos.size());
	}

	@Test
	public void soOPlanoDeAcaoPendenteComResponsavelEhAvisado() {
		StructureLevelInstance semResponsavel = cenario.salvar(massa.novo(StructureLevelInstance.class));
		for (StructureLevelInstance nivel : new StructureLevelInstance[] { semResponsavel, indicador }) {
			for (boolean concluida : new boolean[] { false, true }) {
				ActionPlan acao = massa.novo(ActionPlan.class);
				acao.setLevelInstance(nivel);
				acao.setChecked(concluida);
				acao.setEnd(DateUtils.addDays(new Date(), -1));
				cenario.salvar(acao);
			}
		}
		assertEquals(java.util.Collections.singletonMap("chefe@a.edu.br", 1), avisos("inspectActionPlanMaturity"));
	}
}
