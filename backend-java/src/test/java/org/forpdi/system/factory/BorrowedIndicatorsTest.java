package org.forpdi.system.factory;

import static org.junit.Assert.assertEquals;

import java.util.Collections;

import org.forpdi.core.company.Company;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.planning.attribute.AggregateIndicator;
import org.forpdi.planning.plan.Plan;
import org.forpdi.planning.plan.PlanMacro;
import org.forpdi.planning.structure.StructureLevelInstance;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.junit.Rule;
import org.junit.Test;

public class BorrowedIndicatorsTest {

	@Rule
	public Cenario cenario = new Cenario();

	private Massa massa;

	private StructureLevelInstance nivel(Plan plano, boolean agregado) {
		StructureLevelInstance nivel = massa.novo(StructureLevelInstance.class);
		nivel.setPlan(plano);
		nivel.setAggregate(agregado);
		return cenario.salvar(nivel);
	}

	private Plan plano(PlanMacro pdi) {
		Plan plano = massa.novo(Plan.class);
		plano.setParent(pdi);
		return cenario.salvar(plano);
	}

	private void compor(StructureLevelInstance agregado, StructureLevelInstance componente, boolean excluido) {
		AggregateIndicator vinculo = new AggregateIndicator();
		vinculo.setIndicator(agregado);
		vinculo.setAggregate(componente);
		vinculo.setPercentage(50.0);
		vinculo.setDeleted(excluido);
		cenario.salvar(vinculo);
	}

	@Test
	public void apontaSoOsAgregadosEmUsoCompostosPorIndicadoresDeOutroPdi() {
		Company a = cenario.instituicao("A");
		massa = new Massa(cenario, a, cenario.membro("ana@a.edu.br", a, AccessLevels.MANAGER));
		PlanMacro original = massa.um(PlanMacro.class);
		PlanMacro copia = cenario.salvar(massa.novo(PlanMacro.class));
		StructureLevelInstance componente = nivel(massa.um(Plan.class), false);
		StructureLevelInstance daCopia = nivel(plano(copia), true);
		compor(daCopia, componente, false);
		compor(daCopia, nivel(massa.um(Plan.class), false), false);
		compor(nivel(plano(original), true), componente, false); // outro plano do mesmo PDI
		compor(nivel(plano(copia), true), componente, true);
		compor(nivel(plano(copia), false), componente, false); // deixou de ser agregado
		PlanMacro excluido = massa.novo(PlanMacro.class);
		excluido.setDeleted(true);
		compor(nivel(plano(cenario.salvar(excluido)), true), componente, false);
		cenario.novaRequisicao();
		assertEquals(Collections.singletonList("#/plan/" + copia.getId() + "/details/subplan/level/" + daCopia.getId()),
				new BorrowedIndicators(cenario.dao()).report());
	}
}
