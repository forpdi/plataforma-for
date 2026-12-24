package org.forpdi.dashboard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.forpdi.core.company.Company;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.planning.plan.Plan;
import org.forpdi.planning.plan.PlanController;
import org.forpdi.planning.plan.PlanMacro;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

public class PainelPublicoTest {

	@Rule
	public Cenario cenario = new Cenario();

	private User pessoa;
	private PlanMacro macro;
	private Plan plano;

	@Before
	public void preparar() {
		Company a = cenario.instituicao("A");
		cenario.em(cenario.dominio(a, "a.edu.br"));
		pessoa = cenario.membro("pessoa@a.edu.br", a, AccessLevels.COLABORATOR);
		Massa massa = new Massa(cenario, a, pessoa);
		macro = massa.um(PlanMacro.class);
		plano = massa.um(Plan.class);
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
}
