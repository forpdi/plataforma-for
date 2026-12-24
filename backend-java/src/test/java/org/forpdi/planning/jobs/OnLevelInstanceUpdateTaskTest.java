package org.forpdi.planning.jobs;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.Arrays;

import org.forpdi.core.company.Company;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.planning.attribute.AggregateIndicator;
import org.forpdi.planning.attribute.types.enums.CalculationType;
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

	private void agregar(StructureLevelInstance agregado, StructureLevelInstance componente) {
		agregado.setAggregate(true);
		agregado.setCalculation(CalculationType.NORMAL_AVG);
		agregado.setLevelMinimum(5.0); // sem estes valores, o cálculo pararia antes de chegar ao ciclo
		agregado.setLevelMaximum(15.0);
		cenario.salvar(agregado);
		AggregateIndicator vinculo = new AggregateIndicator();
		vinculo.setIndicator(agregado);
		vinculo.setAggregate(componente);
		vinculo.setPercentage(100.0);
		cenario.salvar(vinculo);
	}

	/** Dados gravados por uma versão anterior ou trazidos em uma importação. */
	@Test(timeout = 20000)
	public void indicadoresAgregadosEmCicloNaoPrendemAFila() {
		StructureLevelInstance proprio = nivel(true, 10.0, null);
		agregar(proprio, proprio);
		StructureLevelInstance um = nivel(true, 10.0, null);
		StructureLevelInstance outro = nivel(true, 10.0, null);
		agregar(um, outro);
		agregar(outro, um);
		tarefa.add(Arrays.asList(proprio, um));
		tarefa.process(cenario.factory());
		assertEquals(10.0, valor(proprio), 0.0001);
		assertEquals("Os dois lados do ciclo são calculados", 10.0, valor(outro), 0.0001);
	}

	@Test
	public void agregadoDeAgregadoTambemEhRecalculado() {
		StructureLevelInstance base = nivel(true, 30.0, null);
		StructureLevelInstance meio = nivel(true, null, null);
		StructureLevelInstance topo = nivel(true, 99.0, null);
		agregar(meio, base);
		agregar(topo, meio);
		tarefa.add(base);
		tarefa.process(cenario.factory());
		assertEquals("Sem valor na base, a média do agregado é zero", 0.0, valor(meio), 0.0001);
		assertEquals(0.0, valor(topo), 0.0001);
	}

	/** As cópias de planos feitas por versões anteriores têm o desempenho, mas não os limites. */
	@Test
	public void componenteSemLimitesNaoImpedeOCalculo() {
		StructureLevelInstance semLimites = nivel(true, 30.0, null);
		StructureLevelInstance base = nivel(true, null, null);
		StructureLevelInstance topo = nivel(true, 99.0, null);
		agregar(topo, semLimites);
		agregar(topo, base);
		tarefa.add(base);
		tarefa.process(cenario.factory());
		assertEquals(15.0, valor(topo), 0.0001);
	}
}
