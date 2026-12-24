package org.forpdi.system.factory;

import static org.junit.Assert.assertEquals;

import java.io.Serializable;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;

import org.forpdi.core.company.Company;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.planning.attribute.AggregateIndicator;
import org.forpdi.planning.fields.budget.Budget;
import org.forpdi.planning.fields.budget.BudgetElement;
import org.forpdi.planning.structure.StructureLevelInstance;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.forrisco.core.process.Process;
import org.forrisco.core.process.ProcessUnit;
import org.forrisco.risk.objective.RiskActivity;
import org.forrisco.risk.objective.RiskProcess;
import org.forrisco.risk.objective.RiskStrategy;
import org.junit.Rule;
import org.junit.Test;

public class CrossedLinksTest {

	@Rule
	public Cenario cenario = new Cenario();

	private Massa instituicao(String nome) {
		Company company = cenario.instituicao(nome);
		return new Massa(cenario, company, cenario.membro(nome + "@edu.br", company, AccessLevels.MANAGER)).com("Process.file", null);
	}

	@Test
	public void apontaOsVinculosEntreInstituicoes() {
		Massa daA = instituicao("a");
		Massa daB = instituicao("b");
		for (Class<? extends Serializable> tipo : Arrays.asList(RiskStrategy.class, RiskProcess.class, RiskActivity.class, ProcessUnit.class,
				Budget.class, AggregateIndicator.class)) {
			daA.um(tipo);
		}
		assertEquals(Collections.emptyList(), new CrossedLinks(cenario.dao()).report());

		StructureLevelInstance nivelDeA = daA.um(StructureLevelInstance.class);
		Process processoDeA = daA.um(Process.class);
		daB.com("RiskStrategy.structure", nivelDeA).com("AggregateIndicator.aggregate", nivelDeA).com("Budget.budgetElement", daA.um(BudgetElement.class));
		for (String vinculo : new String[] { "RiskProcess", "RiskActivity", "ProcessUnit" }) {
			daB.com(vinculo + ".process", processoDeA);
		}
		assertEquals(new HashSet<>(Arrays.asList(RiskStrategy.TABLE + " " + daB.um(RiskStrategy.class).getId(),
				RiskProcess.TABLE + " " + daB.um(RiskProcess.class).getId(), RiskActivity.TABLE + " " + daB.um(RiskActivity.class).getId(),
				ProcessUnit.TABLE + " " + daB.um(ProcessUnit.class).getId(), Budget.TABLE + " " + daB.um(Budget.class).getId(),
				AggregateIndicator.TABLE + " " + daB.um(AggregateIndicator.class).getId())),
				new HashSet<>(new CrossedLinks(cenario.dao()).report()));
	}
}
