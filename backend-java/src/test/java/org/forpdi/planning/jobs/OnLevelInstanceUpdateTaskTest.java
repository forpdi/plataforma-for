package org.forpdi.planning.jobs;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.forpdi.core.company.Company;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.planning.structure.StructureLevel;
import org.forpdi.planning.structure.StructureLevelInstance;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

public class OnLevelInstanceUpdateTaskTest {

	@Rule
	public Cenario cenario = new Cenario();

	private final OnLevelInstanceUpdateTask tarefa = new OnLevelInstanceUpdateTask();
	private Massa massa;

	@Before
	public void preparar() {
		Company a = cenario.instituicao("A");
		User ana = cenario.membro("ana@a.edu.br", a, AccessLevels.MANAGER);
		massa = new Massa(cenario, a, ana);
	}

	private StructureLevelInstance nivel(boolean indicador, Double valor, Long pai) {
		StructureLevel tipo = massa.novo(StructureLevel.class);
		tipo.setGoal(false);
		tipo.setIndicator(indicador);
		StructureLevelInstance nivel = massa.novo(StructureLevelInstance.class);
		nivel.setLevel(cenario.salvar(tipo));
		nivel.setAggregate(false);
		nivel.setLevelValue(valor);
		nivel.setParent(pai);
		return cenario.salvar(nivel);
	}

	private Double valor(StructureLevelInstance nivel) {
		cenario.novaRequisicao();
		return cenario.dao().exists(nivel.getId(), StructureLevelInstance.class).getLevelValue();
	}

	@Test
	public void indicadorSemMetasFicaSemDesempenho() {
		StructureLevelInstance objetivo = nivel(false, 50.0, null);
		StructureLevelInstance indicador = nivel(true, 80.0, objetivo.getId());
		tarefa.add(indicador);
		tarefa.process(cenario.factory());
		assertNull(valor(indicador));
		assertNull("O nível acima também é recalculado", valor(objetivo));
	}

	@Test
	public void erroEmUmNivelNaoImpedeOsDemais() {
		StructureLevelInstance inexistente = new StructureLevelInstance();
		inexistente.setId(999L);
		StructureLevelInstance objetivo = nivel(false, null, null);
		nivel(false, 40.0, objetivo.getId());
		tarefa.add(inexistente);
		tarefa.add(objetivo);
		tarefa.process(cenario.factory());
		assertEquals(40.0, valor(objetivo), 0.0001);
	}
}
