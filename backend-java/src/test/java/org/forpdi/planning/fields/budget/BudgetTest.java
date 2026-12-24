package org.forpdi.planning.fields.budget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.function.Consumer;

import java.util.LinkedHashMap;
import java.util.Map;
import org.forpdi.planning.plan.Plan;
import br.com.caelum.vraptor.boilerplate.SimpleLogicalDeletableEntity;
import org.forpdi.core.abstractions.BusinessRuleException;
import org.forpdi.core.company.Company;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.planning.attribute.Attribute;
import org.forpdi.planning.attribute.types.BudgetField;
import org.forpdi.planning.fields.FieldsBS;
import org.forpdi.planning.fields.FieldsController;
import org.forpdi.planning.plan.PlanController;
import org.forpdi.planning.plan.PlanMacro;
import org.forpdi.planning.structure.StructureBS;
import org.forpdi.planning.structure.StructureController;
import org.forpdi.planning.structure.StructureLevel;
import org.forpdi.planning.structure.StructureLevelInstance;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.forpdi.testes.Resposta;
import org.hibernate.Session;
import org.hibernate.criterion.Projections;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

public class BudgetTest {

	@Rule
	public Cenario cenario = new Cenario();

	private Company a;
	private User gerente;
	private Massa massa;
	private StructureLevelInstance nivel;

	@Before
	public void preparar() {
		a = cenario.instituicao("A");
		cenario.em(cenario.dominio(a, "a.edu.br"));
		gerente = cenario.membro("gerente@a.edu.br", a, AccessLevels.MANAGER);
		massa = new Massa(cenario, a, gerente);
		nivel = massa.um(StructureLevelInstance.class);
		cenario.como(gerente);
	}

	private Long elemento(String nome, String valor) {
		Resposta resposta = cenario.executar(BudgetController.class, "save", nome, valor, a.getId());
		assertTrue(resposta.toString(), resposta.sucesso());
		return resposta.dados().getAsJsonObject().get("id").getAsLong();
	}

	private Resposta criar(Long elemento, String empenhado, String realizado) {
		return cenario.executar(FieldsController.class, "save", elemento, "Orçamento", empenhado, realizado, nivel.getId());
	}

	private Long criado(Long elemento, String empenhado) {
		Resposta resposta = criar(elemento, empenhado, null);
		assertTrue(resposta.toString(), resposta.sucesso());
		return resposta.dados().getAsJsonObject().getAsJsonObject("budget").get("id").getAsLong();
	}

	private Resposta atualizar(Long orcamento, Long elemento, Double empenhado, Double realizado) {
		return cenario.executar(FieldsController.class, "update", "Orçamento", "x", orcamento, empenhado, realizado,
				elemento);
	}

	private void assertSaldo(double saldo, long vinculos, Long elemento) {
		cenario.novaRequisicao();
		BudgetElement gravado = cenario.dao().exists(elemento, BudgetElement.class);
		assertEquals(saldo, gravado.getBalanceAvailable(), 0.001);
		assertEquals(Long.valueOf(vinculos), gravado.getLinkedObjects());
	}

	@Test
	public void saldoAcompanhaCriacaoEdicaoTrocaEExclusao() {
		Long primeiro = elemento("primeiro", "1000,00");
		Long segundo = elemento("segundo", "500");
		Long orcamento = criado(primeiro, "300,5");
		assertSaldo(699.5, 1, primeiro);

		assertTrue(atualizar(orcamento, primeiro, 400.0, 100.0).sucesso());
		assertSaldo(600, 1, primeiro);

		assertTrue(atualizar(orcamento, segundo, 450.0, null).sucesso());
		assertSaldo(1000, 0, primeiro);
		assertSaldo(50, 1, segundo);

		assertTrue(cenario.executar(FieldsController.class, "deleteBudget", orcamento).sucesso());
		assertSaldo(500, 0, segundo);
		assertEquals("Excluir de novo não devolve o valor outra vez", 400,
				cenario.executar(FieldsController.class, "deleteBudget", orcamento).status());
		assertSaldo(500, 0, segundo);
	}

	/** Grava por fora da requisição em andamento, como faria outra requisição simultânea. */
	private void emOutraRequisicao(Consumer<Session> alteracao) {
		try (Session session = cenario.factory().openSession()) {
			session.beginTransaction();
			alteracao.accept(session);
			session.getTransaction().commit();
		}
	}

	private static void assertRecusada(Runnable operacao) {
		try {
			operacao.run();
		} catch (BusinessRuleException ex) {
			return;
		}
		fail("Usou dados que outra requisição já tinha alterado");
	}

	@Test
	public void aceitaValoresComSeparadorDeMilhar() {
		assertEquals(9876.54, BudgetBS.parseAmount(" 9.876,54 "), 0);
		assertEquals(1000, BudgetBS.parseAmount("1.000"), 0);
		assertEquals(1234567, BudgetBS.parseAmount("1.234.567"), 0);
		assertEquals(9876.54, BudgetBS.parseAmount("9876,54"), 0);
		assertEquals(10.5, BudgetBS.parseAmount("10.5"), 0);
		assertEquals(0.125, BudgetBS.parseAmount("0.125"), 0);
		for (String invalido : new String[] { "1.00,5", "1,000.5", "1.0000" + ",1", "12.34.567" }) {
			Assert.assertThrows(invalido, BusinessRuleException.class, () -> BudgetBS.parseAmount(invalido));
		}
	}

	@Test
	public void alteracaoSimultaneaNaoDevolveOValorDuasVezes() {
		Long elemento = elemento("elemento", "1000");
		Long orcamento = criado(elemento, "300");
		BudgetBS bs = cenario.executarBS(BudgetBS.class);
		Budget lido = bs.exists(orcamento, Budget.class);
		emOutraRequisicao(session -> {
			session.get(Budget.class, orcamento).setDeleted(true);
			session.get(BudgetElement.class, elemento).setBalanceAvailable(1000.0);
			session.get(BudgetElement.class, elemento).setLinkedObjects(0L);
		});
		assertRecusada(() -> bs.remove(lido));
		assertSaldo(1000, 0, elemento);
	}

	@Test
	public void edicaoDoElementoConsideraOrcamentosRecentes() {
		Long elemento = elemento("elemento", "1000");
		Long orcamento = criado(elemento, "300");
		BudgetBS bs = cenario.executarBS(BudgetBS.class);
		BudgetElement lido = bs.exists(elemento, BudgetElement.class);
		emOutraRequisicao(session -> {
			session.get(Budget.class, orcamento).setCommitted(700.0);
			session.get(BudgetElement.class, elemento).setBalanceAvailable(300.0);
		});
		assertRecusada(() -> bs.update(lido, "elemento", 600));
		assertSaldo(300, 1, elemento);
		assertTrue(cenario.executar(BudgetController.class, "update", elemento, "elemento", 800.0).sucesso());
		assertSaldo(100, 1, elemento);

		assertEquals(400, cenario.executar(BudgetController.class, "deleteBdget", elemento).status());
		assertTrue(cenario.executar(FieldsController.class, "deleteBudget", orcamento).sucesso());
		assertTrue(cenario.executar(BudgetController.class, "deleteBdget", elemento).sucesso());
		assertEquals("Elemento excluído não recebe orçamento", 400, criar(elemento, "1", null).status());
	}

	@Test
	public void valorDevolvidoNaExclusaoNaoVemDoCliente() {
		Long elemento = elemento("elemento", "1000");
		Long orcamento = criado(elemento, "100");
		String json = "{\"id\":" + orcamento + ",\"idBudgetElement\":" + elemento + ",\"committed\":999999}";
		assertTrue(cenario.enviarJson(FieldsController.class, "deleteBudget", json).sucesso());
		assertSaldo(1000, 0, elemento);
	}

	@Test
	public void recusaValoresInvalidosSemAlterarOSaldo() {
		Long elemento = elemento("elemento", "1000");
		for (String valor : new String[] { "-1", "NaN", "Infinity", "1001", "abc" }) {
			assertEquals(valor, 400, criar(elemento, valor, null).status());
		}
		assertEquals("Realizado maior que o empenhado", 400, criar(elemento, "10", "11").status());
		assertSaldo(1000, 0, elemento);

		Long orcamento = criado(elemento, "100");
		for (Double valor : new Double[] { -1.0, Double.NaN, 1001.0, null }) {
			assertEquals(400, atualizar(orcamento, elemento, valor, 0.0).status());
		}
		assertSaldo(900, 1, elemento);
		assertEquals(400, cenario.executar(BudgetController.class, "save", "negativo", "-5", a.getId()).status());
	}

	@Test
	public void excluirONivelDevolveOSaldo() {
		Long elemento = elemento("elemento", "1000");
		criado(elemento, "100");
		StructureLevelInstance pedido = new StructureLevelInstance();
		pedido.setId(nivel.getId());
		cenario.executar(StructureController.class, "deleteLevelAttributesInstance", pedido);
		assertSaldo(1000, 0, elemento);
		assertTrue(cenario.dao().exists(nivel.getId(), StructureLevelInstance.class).isDeleted());
	}

	@Test
	public void excluirVariasMetasDevolveOSaldoESoAceitaMetas() {
		Long elemento = elemento("elemento", "1000");
		criado(elemento, "100");
		String json = "{\"list\":{\"list\":[" + nivel.getId() + "],\"total\":1}}";
		assertEquals("O nível não é uma meta", 400,
				cenario.enviarJson(StructureController.class, "deleteManyGoals", json).status());
		assertSaldo(900, 1, elemento);

		StructureLevel tipo = cenario.dao().exists(nivel.getLevel().getId(), StructureLevel.class);
		tipo.setGoal(true);
		cenario.dao().persist(tipo);
		Resposta resposta = cenario.enviarJson(StructureController.class, "deleteManyGoals", json);
		assertTrue(resposta.toString(), resposta.sucesso());
		assertSaldo(1000, 0, elemento);
	}

	/** Uma importação de uma versão anterior podia repetir a subação. */
	@Test
	public void orcamentoUsaOProprioElementoMesmoComOutroDeMesmoNome() {
		Long primeiro = elemento("repetida", "1000");
		criado(primeiro, "300");
		BudgetElement outro = new BudgetElement();
		outro.setSubAction("repetida");
		outro.setBudgetLoa(5);
		outro.setBalanceAvailable(5);
		outro.setCompany(a);
		cenario.salvar(outro);
		cenario.novaRequisicao();
		assertEquals(700, cenario.executarBS(FieldsBS.class).getBudgets(nivel).get(0).getBalanceAvailable(), 0.001);
	}

	/** Uma importação ou cópia pode comprometer mais do que o elemento tem. */
	@Test
	public void saldoNegativoNaoImpedeManterOuReduzirOsValores() {
		massa.com("Attribute.type", BudgetField.class.getCanonicalName()).um(Attribute.class);
		Long elemento = elemento("estourado", "1000");
		Long orcamento = criado(elemento, "600");
		cenario.novaRequisicao();
		StructureLevelInstance copia = cenario.dao().exists(nivel.getId(), StructureLevelInstance.class);
		cenario.como(gerente);
		assertTrue(cenario.executarBS(StructureBS.class).duplicateAttributeInstance(copia, copia));
		cenario.executarBS(BudgetBS.class).settlePlan(massa.um(PlanMacro.class));
		assertSaldo(-200, 2, elemento);
		assertTrue(atualizar(orcamento, elemento, 600.0, null).sucesso());
		assertTrue(atualizar(orcamento, elemento, 500.0, null).sucesso());
		assertEquals(400, atualizar(orcamento, elemento, 501.0, null).status());
		assertSaldo(-100, 2, elemento);
		assertTrue(cenario.executar(BudgetController.class, "update", elemento, "outro nome", 1050.0).sucesso());
		assertEquals(400, cenario.executar(BudgetController.class, "update", elemento, "outro nome", 1040.0).status());
		assertSaldo(-50, 2, elemento);
	}

	/** As versões anteriores não contavam os orçamentos das cópias de planos e deixavam excluir o elemento deles. */
	@Test
	public void orcamentosNaoContadosPelasVersoesAnteriores() {
		massa.com("Attribute.type", BudgetField.class.getCanonicalName()).um(Attribute.class);
		Long elemento = elemento("Bolsas", "1000");
		Long orcamento = criado(elemento, "300");
		emOutraRequisicao(session -> {
			session.get(BudgetElement.class, elemento).setBalanceAvailable(1000.0);
			session.get(BudgetElement.class, elemento).setLinkedObjects(0L);
		});
		cenario.novaRequisicao();
		assertEquals("Ainda tem orçamento", 400, cenario.executar(BudgetController.class, "deleteBdget", elemento).status());
		assertTrue(atualizar(orcamento, elemento, 400.0, null).sucesso());
		assertSaldo(600, 1, elemento);

		emOutraRequisicao(session -> session.get(BudgetElement.class, elemento).setDeleted(true));
		cenario.novaRequisicao();
		StructureLevelInstance origem = cenario.dao().exists(nivel.getId(), StructureLevelInstance.class);
		assertTrue("O nível é copiado por inteiro",
				cenario.executarBS(StructureBS.class).duplicateAttributeInstance(origem, origem));
		assertEquals(400, atualizar(orcamento, elemento, 100.0, null).status());
		assertTrue("Pode ir para outro elemento", atualizar(orcamento, elemento("Outro", "500"), 100.0, null).sucesso());
		assertTrue(cenario.executar(FieldsController.class, "deleteBudget", ultimoOrcamento()).sucesso());
	}

	private Long ultimoOrcamento() {
		cenario.novaRequisicao();
		return (Long) cenario.dao().newCriteria(Budget.class).setProjection(Projections.max("id")).uniqueResult();
	}

	@Test
	public void copiarOPdiDescontaOsOrcamentosDaCopia() {
		massa.com("Attribute.type", BudgetField.class.getCanonicalName()).um(Attribute.class);
		Long elemento = elemento("Bolsas", "1000");
		criado(elemento, "300");
		cenario.como(cenario.membro("admin@a.edu.br", a, AccessLevels.COMPANY_ADMIN));
		PlanMacro copia = massa.novo(PlanMacro.class);
		copia.setId(massa.um(PlanMacro.class).getId());
		Resposta resposta = cenario.executar(PlanController.class, "duplicate", copia, true, true, false, false);
		assertTrue(resposta.toString(), resposta.sucesso());
		assertSaldo(400, 2, elemento);
	}

	/** Copiar ou importar um PDI e depois excluí-lo não pode prender o saldo. */
	@Test
	public void excluirOPdiDevolveOSaldo() {
		Long elemento = elemento("Bolsas", "1000");
		criado(elemento, "600");
		assertSaldo(400, 1, elemento);
		User administrador = cenario.membro("admin@a.edu.br", a, AccessLevels.COMPANY_ADMIN);
		cenario.como(administrador);
		assertTrue(cenario.executar(PlanController.class, "deleteMacro", massa.um(PlanMacro.class).getId()).sucesso());
		assertSaldo(1000, 0, elemento);
		cenario.como(administrador);
		assertTrue(cenario.executar(BudgetController.class, "update", elemento, "Bolsas", 500.0).sucesso());
		assertSaldo(500, 0, elemento);
		cenario.como(administrador);
		assertTrue(cenario.executar(BudgetController.class, "deleteBdget", elemento).sucesso());
	}

	@Test
	public void orcamentosDeNiveisEPlanosExcluidosNaoContam() {
		Long elemento = elemento("Bolsas", "1000");
		criado(elemento, "300");
		Map<Class<? extends SimpleLogicalDeletableEntity>, Long> donos = new LinkedHashMap<>();
		donos.put(StructureLevelInstance.class, nivel.getId());
		donos.put(Plan.class, nivel.getPlan().getId());
		donos.put(PlanMacro.class, massa.um(PlanMacro.class).getId());
		donos.forEach((tipo, id) -> {
			emOutraRequisicao(session -> session.get(tipo, id).setDeleted(true));
			cenario.novaRequisicao();
			BudgetBS.settleAll(cenario.dao());
			assertSaldo(1000, 0, elemento);
			emOutraRequisicao(session -> session.get(tipo, id).setDeleted(false));
			cenario.novaRequisicao();
			BudgetBS.settleAll(cenario.dao());
			assertSaldo(700, 1, elemento);
		});
	}
}
