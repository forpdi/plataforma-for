package org.forpdi.dashboard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.forpdi.core.company.Company;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.planning.fields.budget.Budget;
import org.forpdi.planning.fields.budget.BudgetElement;
import org.forpdi.planning.plan.PlanMacro;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.forpdi.testes.Resposta;
import org.forrisco.core.item.PlanRiskSubItem;
import org.forrisco.core.item.PlanRiskSubItemField;
import org.forrisco.core.plan.PlanRisk;
import org.forrisco.core.plan.PlanRiskBS;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

public class DashboardControllerTest {

	@Rule
	public Cenario cenario = new Cenario();

	private Massa massa;

	@Before
	public void preparar() {
		Company a = cenario.instituicao("A");
		cenario.em(cenario.dominio(a, "a.edu.br"));
		User gerente = cenario.membro("gerente@a.edu.br", a, AccessLevels.COMPANY_ADMIN);
		massa = new Massa(cenario, a, gerente);
		cenario.como(gerente);
	}

	private BudgetElement elemento(double valor) {
		BudgetElement elemento = massa.novo(BudgetElement.class);
		elemento.setBudgetLoa(valor);
		return cenario.salvar(elemento);
	}

	private void orcamento(BudgetElement elemento) {
		Budget orcamento = massa.novo(Budget.class);
		orcamento.setBudgetElement(elemento);
		cenario.salvar(orcamento);
	}

	@Test
	public void totalPlanejadoContaCadaElementoUmaVez() {
		BudgetElement primeiro = elemento(1000);
		BudgetElement segundo = elemento(500);
		for (int i = 0; i < 3; i++) {
			orcamento(primeiro);
			orcamento(segundo);
		}
		Resposta resposta = cenario.executar(DashboardController.class, "listBudgets",
				massa.um(PlanMacro.class).getId(), null, null, null);
		assertTrue(resposta.toString(), resposta.sucesso());
		assertEquals(1500, resposta.dados().getAsJsonObject().get("planned").getAsDouble(), 0.001);
	}

	@Test
	public void buscaEncontraSubitemComVariosCampos() {
		PlanRiskSubItem subitem = massa.um(PlanRiskSubItem.class);
		for (int i = 0; i < 3; i++) {
			PlanRiskSubItemField campo = massa.novo(PlanRiskSubItemField.class);
			campo.setDescription("texto procurado");
			cenario.salvar(campo);
		}
		PlanRiskBS bs = cenario.executarBS(PlanRiskBS.class);
		PlanRisk plano = bs.exists(massa.um(PlanRisk.class).getId(), PlanRisk.class);
		assertEquals(subitem.getId(), bs.listSubitemTerms(plano, "procurado", null, 0).get(0).getId());
	}
}
