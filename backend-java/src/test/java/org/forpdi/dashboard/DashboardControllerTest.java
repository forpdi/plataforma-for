package org.forpdi.dashboard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.hibernate.stat.Statistics;
import org.forpdi.planning.attribute.Attribute;
import org.forpdi.planning.attribute.AttributeHelper;
import org.forpdi.planning.attribute.AttributeInstance;
import org.forpdi.planning.attribute.types.ResponsibleField;
import org.forpdi.planning.structure.StructureBS;
import org.forpdi.planning.structure.StructureLevelInstance;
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

	private Company a;
	private Massa massa;

	@Before
	public void preparar() {
		a = cenario.instituicao("A");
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

	private StructureLevelInstance nivel(String nome, StructureLevelInstance pai) {
		StructureLevelInstance nivel = massa.novo(StructureLevelInstance.class);
		nivel.setName(nome);
		nivel.setParent(pai == null ? null : pai.getId());
		return cenario.salvar(nivel);
	}

	private void valor(StructureLevelInstance nivel, Attribute atributo, Object valor) {
		AttributeInstance instancia = massa.novo(AttributeInstance.class);
		instancia.setLevelInstance(nivel);
		instancia.setAttribute(atributo);
		instancia.setValue(String.valueOf(valor));
		cenario.salvar(instancia);
	}

	@Test
	public void aPolaridadeDoIndicadorValeParaTodasAsMetas() {
		Attribute polaridade = massa.novo(Attribute.class);
		polaridade.setPolarityField(true);
		cenario.salvar(polaridade);
		StructureLevelInstance indicador = nivel("Indicador", null);
		valor(indicador, polaridade, "Menor-melhor");
		List<StructureLevelInstance> metas = Arrays.asList(nivel("Meta 1", indicador), nivel("Meta 2", indicador), nivel("Solta", null));
		Map<Long, AttributeInstance> mapa = cenario.executarBS(AttributeHelper.class).generatePolarityMap(metas);
		assertEquals("Menor-melhor", mapa.get(metas.get(0).getId()).getValue());
		assertEquals("Menor-melhor", mapa.get(metas.get(1).getId()).getValue());
		assertEquals(2, mapa.size());
	}

	/** Quem não administra vê os níveis de que é responsável, os que têm um filho assim e os que estão abaixo deles. */
	@Test
	public void oPainelMostraCadaNivelDaPessoaUmaVez() {
		User ana = cenario.membro("ana@a.edu.br", a, AccessLevels.COLABORATOR);
		Attribute responsavel = massa.novo(Attribute.class);
		responsavel.setType(ResponsibleField.class.getCanonicalName());
		cenario.salvar(responsavel);
		StructureLevelInstance eixo = nivel("Eixo dela", null);
		StructureLevelInstance bisneto = nivel("Bisneto do eixo", nivel("Neto do eixo", nivel("Filho do eixo", eixo)));
		StructureLevelInstance proprio = nivel("Próprio", null);
		StructureLevelInstance comFilho = nivel("Com filho", null);
		StructureLevelInstance outroPai = nivel("De outra pessoa", null);
		StructureLevelInstance comFilhoExcluido = nivel("Com filho excluído", null);
		StructureLevelInstance excluido = nivel("Excluído", comFilhoExcluido);
		excluido.setDeleted(true);
		cenario.salvar(excluido);
		for (StructureLevelInstance nivel : new StructureLevelInstance[] { eixo, proprio, nivel("Filho", comFilho), excluido }) {
			valor(nivel, responsavel, ana.getId());
		}
		valor(outroPai, responsavel, massa.um(User.class).getId());

		List<StructureLevelInstance> todos = Arrays.asList(outroPai, bisneto, proprio, comFilho, comFilhoExcluido);
		cenario.como(ana);
		assertEquals(Arrays.asList(bisneto, proprio, comFilho), cenario.executarBS(StructureBS.class).filterByResponsible(todos));

		int valor = 1;
		for (StructureLevelInstance nivel : todos) {
			Budget orcamento = massa.novo(Budget.class);
			orcamento.setLevelInstance(nivel);
			orcamento.setCommitted((double) valor);
			cenario.salvar(orcamento);
			valor *= 10;
		}
		cenario.como(ana);
		Resposta resposta = cenario.executar(DashboardController.class, "listBudgets", null, null, null, null);
		assertEquals(resposta.toString(), 1110, resposta.dados().getAsJsonObject().get("committed").getAsDouble(), 0.001);
	}

	private long consultasDoOrcamento(User pessoa, int novos) {
		for (int i = 0; i < novos; i++) {
			Budget orcamento = massa.novo(Budget.class);
			orcamento.setLevelInstance(nivel("Nível " + i, nivel("Pai " + i, null)));
			cenario.salvar(orcamento);
		}
		cenario.como(pessoa);
		Statistics estatisticas = cenario.factory().getStatistics();
		estatisticas.setStatisticsEnabled(true);
		estatisticas.clear();
		assertTrue(cenario.executar(DashboardController.class, "listBudgets", null, null, null, null).sucesso());
		return estatisticas.getPrepareStatementCount();
	}

	/** Com uma sequência de consultas para cada orçamento, um volume grande passava de 40 segundos. */
	@Test
	public void oOrcamentoDoPainelNaoConsultaNivelPorNivel() {
		User ana = cenario.membro("ana@a.edu.br", a, AccessLevels.COLABORATOR);
		long comPoucos = consultasDoOrcamento(ana, 3);
		assertEquals(comPoucos, consultasDoOrcamento(ana, 20));
	}

	@Test
	public void objetivoExcluidoNaoApareceNoPainel() {
		massa.com("StructureLevel.objective", true);
		StructureLevelInstance emUso = nivel("Em uso", null);
		StructureLevelInstance excluido = nivel("Excluído", null);
		excluido.setDeleted(true);
		cenario.salvar(excluido);
		List<StructureLevelInstance> objetivos = cenario.executarBS(StructureBS.class).listObjectives(null, null).getList();
		assertTrue(objetivos.contains(emUso));
		assertFalse(objetivos.contains(excluido));
	}
}
