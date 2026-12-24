package org.forrisco.core;

import static org.junit.Assert.assertEquals;

import java.io.Serializable;
import java.util.Arrays;

import org.forpdi.core.company.Company;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.forrisco.core.item.FieldItem;
import org.forrisco.core.item.Item;
import org.forrisco.core.item.PlanRiskItem;
import org.forrisco.core.item.PlanRiskItemController;
import org.forrisco.core.item.PlanRiskItemField;
import org.forrisco.core.plan.PlanRisk;
import org.forrisco.core.plan.PlanRiskController;
import org.forrisco.core.policy.Policy;
import org.forrisco.core.policy.PolicyController;
import org.forrisco.core.process.Process;
import org.forrisco.core.process.ProcessController;
import org.forrisco.core.process.ProcessUnit;
import org.forrisco.core.unit.Unit;
import org.forrisco.core.unit.UnitController;
import org.forrisco.risk.Contingency;
import org.forrisco.risk.Incident;
import org.forrisco.risk.Monitor;
import org.forrisco.risk.PreventiveAction;
import org.forrisco.risk.Risk;
import org.forrisco.risk.RiskController;
import org.forrisco.risk.RiskLevel;
import org.hibernate.Session;
import org.hibernate.criterion.Restrictions;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

/** Uma falha no meio de uma operação não pode deixar só uma parte dela gravada. */
public class OperacoesCompletasTest {

	@Rule
	public Cenario cenario = new Cenario();

	private Massa massa;
	private User admin;

	@Before
	public void preparar() {
		Company a = cenario.instituicao("A");
		cenario.em(cenario.dominio(a, "a.edu.br"));
		admin = cenario.membro("admin@a.edu.br", a, AccessLevels.COMPANY_ADMIN);
		massa = new Massa(cenario, a, admin);
		cenario.como(admin);
	}

	/** O banco passa a recusar o que não atender à condição. */
	private void exigir(String tabela, String condicao) {
		alterar("alter table " + tabela + " add constraint falha check (" + condicao + ")");
	}

	private void liberar(String tabela) {
		alterar("alter table " + tabela + " drop constraint falha");
	}

	private void alterar(String comando) {
		cenario.novaRequisicao();
		try (Session session = cenario.factory().openSession()) {
			session.beginTransaction();
			session.createNativeQuery(comando).executeUpdate();
			session.getTransaction().commit();
		}
		cenario.como(admin);
	}

	@SafeVarargs
	private final void assertAtivos(int quantidade, Class<? extends Serializable>... tipos) {
		cenario.novaRequisicao();
		for (Class<? extends Serializable> tipo : tipos) {
			assertEquals(tipo.getSimpleName(), quantidade,
					cenario.dao().newCriteria(tipo).add(Restrictions.eq("deleted", false)).list().size());
		}
	}

	private void assertStatus(int status, Class<?> controller, String metodo, Object... argumentos) {
		assertEquals(status, cenario.executar(controller, metodo, argumentos).status());
	}

	@Test
	public void exclusaoDeRisco() {
		for (Class<?> tipo : Arrays.asList(Risk.class, Monitor.class, Incident.class, Contingency.class, PreventiveAction.class)) {
			massa.um(tipo);
		}
		Long risco = massa.um(Risk.class).getId();
		exigir(Risk.TABLE, "deleted = false");
		assertStatus(400, RiskController.class, "deleteRisk", risco);
		assertAtivos(1, Risk.class, Monitor.class, Incident.class, Contingency.class, PreventiveAction.class);
		liberar(Risk.TABLE);
		assertStatus(200, RiskController.class, "deleteRisk", risco);
		assertAtivos(0, Risk.class, Monitor.class, Incident.class, Contingency.class, PreventiveAction.class);
	}

	@Test
	public void exclusaoDePolitica() {
		massa.um(FieldItem.class);
		massa.um(RiskLevel.class);
		Long politica = massa.um(Policy.class).getId();
		exigir(Policy.TABLE, "deleted = false");
		assertStatus(400, PolicyController.class, "deletePolicy", politica);
		assertAtivos(1, Policy.class, Item.class, FieldItem.class, RiskLevel.class);
		liberar(Policy.TABLE);
		assertStatus(200, PolicyController.class, "deletePolicy", politica);
		assertAtivos(0, Policy.class, Item.class, FieldItem.class, RiskLevel.class);
	}

	@Test
	public void exclusaoDePlanoDeRisco() {
		massa.um(PlanRiskItemField.class);
		massa.um(ProcessUnit.class);
		Long plano = massa.um(PlanRisk.class).getId();
		exigir(PlanRisk.TABLE, "deleted = false");
		assertStatus(400, PlanRiskController.class, "deletePlanRisk", plano);
		assertAtivos(1, PlanRisk.class, PlanRiskItem.class, PlanRiskItemField.class, Unit.class, Process.class, ProcessUnit.class);
		liberar(PlanRisk.TABLE);
		assertStatus(200, PlanRiskController.class, "deletePlanRisk", plano);
		assertAtivos(0, PlanRisk.class, PlanRiskItem.class, PlanRiskItemField.class, Unit.class, Process.class, ProcessUnit.class);
	}

	@Test
	public void cadastroDePolitica() {
		Policy politica = massa.novo(Policy.class);
		politica.setRisk_level(new String[][] { { "Leve", "Grave" }, { "0", "cor inválida" } });
		assertStatus(400, PolicyController.class, "savePolicy", politica);
		assertAtivos(0, Policy.class, RiskLevel.class);
		politica.setRisk_level(new String[][] { { "Leve", "Crítico" }, { "0", "1" } });
		assertStatus(400, PolicyController.class, "savePolicy", politica); // a matriz ainda usa "Grave"
		assertAtivos(0, Policy.class, RiskLevel.class);
		politica.setRisk_level(new String[][] { { "Leve", "Grave" }, { "0", "1" } });
		assertStatus(200, PolicyController.class, "savePolicy", politica);
		assertAtivos(2, RiskLevel.class);
	}

	@Test
	public void copiaDeUnidade() {
		Risk risco = massa.um(Risk.class);
		Unit unidade = massa.um(Unit.class);
		PlanRisk plano = massa.um(PlanRisk.class);
		exigir(Risk.TABLE, "id <= " + risco.getId());
		assertStatus(400, UnitController.class, "duplicateUnit", Arrays.asList(unidade), plano);
		assertAtivos(1, Unit.class, Risk.class);
		liberar(Risk.TABLE);
		assertStatus(200, UnitController.class, "duplicateUnit", Arrays.asList(unidade), plano);
		assertAtivos(2, Unit.class, Risk.class);
	}

	@Test
	public void copiaDeItemDoPlanoDeRisco() {
		PlanRiskItemField campo = massa.um(PlanRiskItemField.class);
		PlanRisk plano = massa.um(PlanRisk.class);
		Long item = massa.um(PlanRiskItem.class).getId();
		exigir(PlanRiskItemField.TABLE, "id <= " + campo.getId());
		assertStatus(400, PlanRiskItemController.class, "duplicateItem", Arrays.asList(referencia(item)), plano);
		assertAtivos(1, PlanRiskItem.class, PlanRiskItemField.class);
		liberar(PlanRiskItemField.TABLE);
		assertStatus(200, PlanRiskItemController.class, "duplicateItem", Arrays.asList(referencia(item)), plano);
		assertAtivos(2, PlanRiskItem.class, PlanRiskItemField.class);
	}

	private static PlanRiskItem referencia(Long id) {
		PlanRiskItem item = new PlanRiskItem();
		item.setId(id);
		return item;
	}

	@Test
	public void cadastroDeProcesso() {
		Unit unidade = massa.um(Unit.class);
		Unit relacionada = cenario.salvar(massa.novo(Unit.class));
		exigir(ProcessUnit.TABLE, "unit_id <> " + relacionada.getId());
		assertStatus(400, ProcessController.class, "saveProcess", processo(unidade, relacionada));
		assertAtivos(0, Process.class, ProcessUnit.class);
		liberar(ProcessUnit.TABLE);
		assertStatus(200, ProcessController.class, "saveProcess", processo(unidade, relacionada));
		assertAtivos(1, Process.class);
		assertAtivos(2, ProcessUnit.class);
	}

	@Test
	public void exclusaoDeUnidade() {
		massa.um(ProcessUnit.class);
		Long unidade = massa.um(Unit.class).getId();
		exigir(Unit.TABLE, "deleted = false");
		assertStatus(400, UnitController.class, "deleteUnit", unidade);
		assertAtivos(1, Unit.class, Process.class, ProcessUnit.class);
		liberar(Unit.TABLE);
		assertStatus(200, UnitController.class, "deleteUnit", unidade);
		assertAtivos(0, Unit.class, Process.class, ProcessUnit.class);
	}

	@Test
	public void exclusaoDeProcesso() {
		massa.um(ProcessUnit.class);
		Long processo = massa.um(Process.class).getId();
		exigir(ProcessUnit.TABLE, "deleted = false");
		assertStatus(400, ProcessController.class, "deleteProcesses", processo);
		assertAtivos(1, Process.class, ProcessUnit.class);
		liberar(ProcessUnit.TABLE);
		assertStatus(200, ProcessController.class, "deleteProcesses", processo);
		assertAtivos(0, Process.class, ProcessUnit.class);
	}

	@Test
	public void edicaoDeProcesso() {
		massa.um(ProcessUnit.class);
		Process pedido = processo(massa.um(Unit.class), cenario.salvar(massa.novo(Unit.class)));
		pedido.setId(massa.um(Process.class).getId());
		pedido.setName("Novo");
		exigir(Process.TABLE, "name <> 'Novo'");
		assertStatus(400, ProcessController.class, "updateProcess", pedido);
		assertAtivos(1, ProcessUnit.class);
		liberar(Process.TABLE);
		assertStatus(200, ProcessController.class, "updateProcess", pedido);
		assertAtivos(2, ProcessUnit.class);
	}

	private static Process processo(Unit unidade, Unit relacionada) {
		Process processo = new Process();
		processo.setName("Processo");
		processo.setObjective("Objetivo");
		processo.setUnit(unidade);
		processo.setRelatedUnits(Arrays.asList(relacionada));
		return processo;
	}
}
