package org.forpdi.dashboard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.forpdi.core.company.Company;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.planning.plan.Plan;
import org.forpdi.planning.plan.PlanController;
import org.forpdi.planning.plan.PlanMacro;
import org.forpdi.planning.structure.StructureController;
import org.forpdi.planning.structure.StructureLevel;
import org.forpdi.planning.structure.StructureLevelInstance;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.forpdi.testes.Resposta;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

public class PainelPublicoTest {

	@Rule
	public Cenario cenario = new Cenario();

	private User pessoa;
	private PlanMacro macro;
	private Plan plano;
	private StructureLevelInstance meta;

	@Before
	public void preparar() {
		Company a = cenario.instituicao("A");
		cenario.em(cenario.dominio(a, "a.edu.br"));
		pessoa = cenario.membro("pessoa@a.edu.br", a, AccessLevels.COLABORATOR);
		Massa massa = new Massa(cenario, a, pessoa);
		macro = massa.um(PlanMacro.class);
		plano = massa.um(Plan.class);
		Long pai = null;
		for (int i = 0; i < 3; i++) { // eixo, objetivo e indicador
			StructureLevelInstance nivel = massa.com("StructureLevelInstance.parent", pai).novo(StructureLevelInstance.class);
			nivel.setName("Nível reservado");
			pai = cenario.salvar(nivel).getId();
		}
		StructureLevel tipoMeta = massa.novo(StructureLevel.class);
		tipoMeta.setGoal(true);
		meta = massa.com("StructureLevelInstance.level", cenario.salvar(tipoMeta))
				.com("StructureLevelInstance.parent", pai).novo(StructureLevelInstance.class);
		meta.setName("Meta reservada");
		cenario.salvar(meta);
	}

	private void assertVisivel(boolean esperado) {
		int status = esperado ? 200 : 400;
		assertEquals(status, cenario.executar(PlanController.class, "listPlans", macro.getId(), 0).status());
		assertEquals(status, cenario
				.executar(DashboardController.class, "communityInfoTable", null, plano.getId(), null, 1, 10).status());
		for (Long id : new Long[] { null, plano.getId() }) {
			assertEquals(status, cenario
					.executar(DashboardController.class, "listLevelSonsForGraph", macro.getId(), id, null, 1, 10).status());
			assertEquals(status,
					cenario.executar(DashboardController.class, "communityPlanDetails", macro.getId(), id).status());
		}
	}

	@Test
	public void planoArquivadoSoApareceParaQuemEstaAutenticado() {
		cenario.anonimo();
		assertVisivel(true);

		PlanMacro gravado = cenario.dao().exists(macro.getId(), PlanMacro.class);
		gravado.setArchived(true);
		cenario.dao().persist(gravado);
		assertVisivel(false);
		assertEquals(401, cenario.executar(PlanController.class, "listMacrosArchived", 0).status());

		cenario.como(pessoa);
		assertVisivel(true);
		assertTrue(cenario.executar(PlanController.class, "listMacrosArchived", 0).sucesso());
	}

	/** Consultas sem o plano, ou com um nível no lugar dele. */
	private void assertAparece(boolean esperado) {
		Resposta[] respostas = {
				cenario.executar(DashboardController.class, "communityInfoTable", null, null, null, 1, 10),
				cenario.executar(DashboardController.class, "listLevelSonsForGraph", null, null, meta.getParent(), 1, 10),
				cenario.executar(StructureController.class, "listLevelSonsForFilter", plano.getId(), meta.getParent()),
				cenario.executar(StructureController.class, "listLevelSonsForFilter", null, meta.getParent()) };
		for (int i = 0; i < respostas.length; i++) {
			assertTrue(i + ": " + respostas[i], respostas[i].sucesso());
			assertEquals(i + ": " + respostas[i].corpo(), esperado, respostas[i].corpo().contains(" reservad"));
		}
	}

	@Test
	public void consultaAbertaNaoMostraPlanoForaDeVigor() {
		cenario.anonimo();
		assertAparece(true);

		Plan gravado = cenario.dao().exists(plano.getId(), Plan.class);
		gravado.setArchived(true);
		cenario.dao().persist(gravado);
		assertAparece(false);

		gravado = cenario.dao().exists(plano.getId(), Plan.class);
		gravado.setArchived(false);
		gravado.setDeleted(true);
		cenario.dao().persist(gravado);
		assertAparece(false);

		gravado = cenario.dao().exists(plano.getId(), Plan.class);
		gravado.setDeleted(false);
		cenario.dao().persist(gravado);
		PlanMacro doPlano = cenario.dao().exists(macro.getId(), PlanMacro.class);
		doPlano.setArchived(true);
		cenario.dao().persist(doPlano);
		assertAparece(false);
	}

	@Test
	public void painelDesabilitadoSoRespondeAQuemEstaAutenticado() {
		cenario.anonimo();
		assertTrue(cenario.executar(PlanController.class, "listMacros", 0).sucesso());
		Company gravada = cenario.dao().exists(macro.getCompany().getId(), Company.class);
		gravada.setShowDashboard(false);
		cenario.dao().persist(gravada);
		cenario.anonimo();
		assertPainel(400);
		cenario.como(pessoa);
		assertPainel(200);
	}

	private void assertPainel(int status) {
		assertVisivel(status == 200);
		assertEquals(status, cenario.executar(PlanController.class, "listMacros", 0).status());
		assertEquals(status, cenario.executar(DashboardController.class, "communityPlanDetails", null, null).status());
		assertEquals(status, cenario.executar(DashboardController.class, "communityInfoTable", null, null, null, 1, 10).status());
		assertEquals(status,
				cenario.executar(DashboardController.class, "listLevelSonsForGraph", null, null, null, 1, 10).status());
		assertEquals(status,
				cenario.executar(StructureController.class, "listLevelSonsForFilter", null, meta.getParent()).status());
	}
}
