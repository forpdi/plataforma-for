package org.forrisco.core.item;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.Serializable;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Supplier;

import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceException;

import org.forpdi.core.company.Company;
import org.forpdi.core.tenancy.Transactions;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.planning.attribute.Attribute;
import org.forpdi.planning.attribute.types.BudgetField;
import org.forpdi.planning.fields.budget.Budget;
import org.forpdi.planning.fields.budget.BudgetElement;
import org.forpdi.planning.plan.PlanController;
import org.forpdi.planning.plan.PlanMacro;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.forpdi.testes.Resposta;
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
import org.hibernate.LockOptions;
import org.hibernate.Session;
import org.hibernate.criterion.Restrictions;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

import br.com.caelum.vraptor.boilerplate.HibernateDAO;
import br.com.caelum.vraptor.boilerplate.SimpleLogicalDeletableEntity;
import br.com.caelum.vraptor.boilerplate.bean.PaginatedList;

public class ItensTest {

	@Rule
	public Cenario cenario = new Cenario();

	private Massa massa;
	private Massa outra;

	@Before
	public void preparar() {
		Company a = cenario.instituicao("A");
		Company b = cenario.instituicao("B");
		cenario.em(cenario.dominio(a, "a.edu.br"));
		User admin = cenario.membro("admin@a.edu.br", a, AccessLevels.COMPANY_ADMIN);
		massa = new Massa(cenario, a, admin);
		outra = new Massa(cenario, b, cenario.membro("admin@b.edu.br", b, AccessLevels.COMPANY_ADMIN));
		cenario.como(admin);
	}

	private long ativos(Class<?> tipo) {
		cenario.novaRequisicao();
		return cenario.dao().newCriteria(tipo.asSubclass(Serializable.class))
				.add(Restrictions.eq("deleted", false)).list().size();
	}

	private static FieldItem campo(String valor) {
		FieldItem campo = new FieldItem();
		campo.setValue(valor);
		campo.setText(true);
		return campo;
	}

	private static PlanRiskItemField campoDoPlano(String nome) {
		PlanRiskItemField campo = new PlanRiskItemField();
		campo.setName(nome);
		campo.setText(true);
		return campo;
	}

	@Test
	public void erroNaTrocaDosCamposMantemOsAntigos() {
		Item item = massa.um(Item.class);
		massa.um(FieldItem.class);
		Item pedido = new Item();
		pedido.setId(item.getId());
		pedido.setName("novo");
		pedido.setFieldItem(Arrays.asList(campo("um"), campo(null)));
		assertEquals(400, cenario.executar(ItemController.class, "updateItem", pedido).status());
		assertEquals(1, ativos(FieldItem.class));

		pedido.setFieldItem(Arrays.asList(campo("um"), campo("dois")));
		assertTrue(cenario.executar(ItemController.class, "updateItem", pedido).sucesso());
		assertEquals(2, ativos(FieldItem.class));
	}

	@Test
	public void itemDoPlanoSoRespondeSucessoComOsCamposGravados() {
		PlanRiskItem item = new PlanRiskItem();
		item.setName("item");
		item.setPlanRisk(massa.um(PlanRisk.class));
		item.setPlanRiskItemField(Arrays.asList(campoDoPlano("um"), campoDoPlano(null)));
		assertEquals(400, cenario.executar(PlanRiskItemController.class, "saveItem", item).status());
		assertEquals(0, ativos(PlanRiskItem.class));
		assertEquals(0, ativos(PlanRiskItemField.class));
	}

	@Test
	public void excluirItemSemCamposExcluiOsSubitens() {
		PlanRiskItem item = massa.um(PlanRiskItem.class);
		massa.um(PlanRiskSubItem.class);
		assertTrue(cenario.executar(PlanRiskItemController.class, "deletePlanRiskItem", item.getId()).sucesso());
		assertEquals(0, ativos(PlanRiskSubItem.class));
	}

	@Test
	public void transacaoUnicaContinuaConferindoAInstituicao() {
		Item alheio = outra.novo(Item.class);
		List<RuntimeException> erros = new ArrayList<>();
		Transactions transacoes = cenario.executarBS(Transactions.class);
		HibernateDAO dao = cenario.obter(HibernateDAO.class);
		Item meu = new Item();
		meu.setName("meu");
		meu.setPolicy(massa.um(Policy.class));
		try {
			transacoes.run(() -> {
				dao.persist(meu);
				dao.persist(alheio);
			});
		} catch (RuntimeException ex) {
			erros.add(ex);
		}
		assertEquals(1, erros.size());
		assertEquals("Nada foi gravado", 0, ativos(Item.class));
	}

	@Test
	public void requisicaoContinuaUtilizavelDepoisDeUmaTransacaoDesfeita() {
		Transactions transacoes = cenario.executarBS(Transactions.class);
		HibernateDAO dao = cenario.obter(HibernateDAO.class);
		try {
			transacoes.run(() -> {
				throw new IllegalArgumentException("teste");
			});
		} catch (IllegalArgumentException ex) {
			assertEquals("teste", ex.getMessage());
		}
		Item meu = new Item();
		meu.setName("meu");
		meu.setPolicy(dao.exists(massa.um(Policy.class).getId(), Policy.class));
		transacoes.run(() -> dao.persist(meu));
		assertEquals(1, ativos(Item.class));
	}

	/** O que a outra pessoa faz com o mesmo registro, sem terminar de gravar. */
	private interface Alteracao {
		void executar(Session outra);
	}

	/** Executa a rota enquanto outra pessoa altera o mesmo registro. A rota precisa esperar por ela. */
	private Resposta durante(Alteracao alteracao, Class<?> controller, String metodo, Object... pedido) throws Exception {
		return durante(alteracao, () -> cenario.executar(controller, metodo, pedido));
	}

	private Resposta durante(Alteracao alteracao, Supplier<Resposta> rota) throws Exception {
		return durante(alteracao, outra -> { }, rota);
	}

	/** "Depois" é o que a outra pessoa altera quando a rota já espera por ela. */
	private Resposta durante(Alteracao alteracao, Alteracao depois, Supplier<Resposta> rota) throws Exception {
		cenario.novaRequisicao();
		Session outra = cenario.factory().openSession();
		outra.beginTransaction();
		alteracao.executar(outra);
		outra.flush();
		AtomicBoolean esperou = new AtomicBoolean();
		AtomicReference<Exception> falha = new AtomicReference<>();
		Thread gravacao = new Thread(() -> {
			long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
			while (!esperou.get() && System.nanoTime() < limite) {
				esperou.set(this.alguemEspera());
				LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(5));
			}
			try {
				depois.executar(outra);
				outra.getTransaction().commit();
			} catch (Exception ex) {
				falha.set(ex);
				outra.getTransaction().rollback();
			}
			outra.close();
		});
		gravacao.start();
		Resposta resposta = rota.get();
		gravacao.join();
		assertTrue("As duas alterações precisam ocorrer ao mesmo tempo: " + resposta, esperou.get());
		assertNull("Uma esperou pela outra: " + falha.get(), falha.get());
		return resposta;
	}

	/** O H2 às vezes falha ao listar as sessões, se uma delas termina a transação naquele instante: basta perguntar de novo. */
	private boolean alguemEspera() {
		try (Session vigia = cenario.factory().openSession()) {
			return ((Number) vigia.createNativeQuery("select count(*) from information_schema.sessions where blocker_id is not null")
					.uniqueResult()).intValue() > 0;
		} catch (PersistenceException ex) {
			return false;
		}
	}

	private void salvarDuranteOutraAlteracao(SimpleLogicalDeletableEntity dono, SimpleLogicalDeletableEntity campoDaOutra,
			Class<?> controller, String metodo, Object pedido) throws Exception {
		assertTrue(durante(outra -> {
			outra.get(dono.getClass(), dono.getId(), LockOptions.UPGRADE);
			outra.persist(campoDaOutra);
		}, controller, metodo, pedido).sucesso());
		assertEquals("Só ficam os campos de quem salvou por último", 1, ativos(campoDaOutra.getClass()));

		assertEquals("Outra pessoa excluiu", 400, durante(outra -> outra
				.get(dono.getClass(), dono.getId(), LockOptions.UPGRADE).setDeleted(true), controller, metodo, pedido).status());
		cenario.novaRequisicao();
		assertTrue("Continua excluído", cenario.dao().exists(dono.getId(), dono.getClass()).isDeleted());
	}

	private void excluirDuranteOutraAlteracao(SimpleLogicalDeletableEntity dono, SimpleLogicalDeletableEntity campoDaOutra,
			Class<?> controller, String metodo) throws Exception {
		assertTrue(durante(outra -> {
			outra.get(dono.getClass(), dono.getId(), LockOptions.UPGRADE);
			outra.persist(campoDaOutra);
		}, controller, metodo, dono.getId()).sucesso());
		assertEquals("Nenhum campo fica ativo em um registro excluído", 0, ativos(campoDaOutra.getClass()));
	}

	@Test
	public void excluirDuranteUmaAlteracaoNaoDeixaCamposAtivos() throws Exception {
		excluirDuranteOutraAlteracao(massa.um(SubItem.class), massa.novo(FieldSubItem.class), ItemController.class, "deleteSubitem");
		excluirDuranteOutraAlteracao(massa.um(Item.class), massa.novo(FieldItem.class), ItemController.class, "deleteItem");
		excluirDuranteOutraAlteracao(massa.um(PlanRiskSubItem.class), massa.novo(PlanRiskSubItemField.class),
				PlanRiskItemController.class, "deletePlanRiskSubItem");
		excluirDuranteOutraAlteracao(massa.um(PlanRiskItem.class), massa.novo(PlanRiskItemField.class),
				PlanRiskItemController.class, "deletePlanRiskItem");
	}

	/** As telas mandam só o id do registro acima. */
	private Resposta criar(Class<?> controller, String metodo, String parametro, String dono, Long idDoDono, String campos) {
		cenario.novaRequisicao();
		return cenario.enviarJson(controller, metodo, "{\"" + parametro + "\":{\"name\":\"Novo\",\"" + dono + "\":{\"id\":" + idDoDono + "},"
				+ campos + "}}");
	}

	private void assertCriadoPorInteiroOuNao(Class<?> controller, String metodo, String parametro, String dono, Long idDoDono,
			String lista, Class<? extends Serializable> tipo, Class<? extends Serializable> campo) {
		String valido = "{\"name\":\"um\",\"value\":\"um\",\"isText\":true,\"description\":\"x\"}";
		long existentes = ativos(tipo);
		long camposExistentes = ativos(campo);
		assertEquals(metodo, 400,
				criar(controller, metodo, parametro, dono, idDoDono, "\"" + lista + "\":[" + valido + ",{}]").status());
		assertEquals(metodo, 400, criar(controller, metodo, parametro, dono, 999L, "\"" + lista + "\":[" + valido + "]").status());
		assertEquals(metodo, existentes, ativos(tipo));
		assertEquals(metodo, camposExistentes, ativos(campo));

		Resposta resposta = criar(controller, metodo, parametro, dono, idDoDono, "\"" + lista + "\":[" + valido + "," + valido + "]");
		assertTrue(metodo + ": " + resposta, resposta.sucesso());
		assertEquals(metodo, existentes + 1, ativos(tipo));
		assertEquals(metodo, camposExistentes + 2, ativos(campo));
	}

	@Test
	public void itensESubitensSaoCriadosComOsCamposOuNaoSaoCriados() {
		assertCriadoPorInteiroOuNao(ItemController.class, "saveItem", "item", "policy", massa.um(Policy.class).getId(),
				"fieldItem", Item.class, FieldItem.class);
		assertCriadoPorInteiroOuNao(ItemController.class, "saveSubitem", "subitem", "item", massa.um(Item.class).getId(),
				"fieldSubItem", SubItem.class, FieldSubItem.class);
		assertCriadoPorInteiroOuNao(PlanRiskItemController.class, "saveItem", "planRiskItem", "planRisk",
				massa.um(PlanRisk.class).getId(), "planRiskItemField", PlanRiskItem.class, PlanRiskItemField.class);
		assertCriadoPorInteiroOuNao(PlanRiskItemController.class, "saveSubItem", "planRiskSubItem", "planRiskItem",
				massa.um(PlanRiskItem.class).getId(), "planRiskSubItemField", PlanRiskSubItem.class, PlanRiskSubItemField.class);
	}

	/** Outra pessoa mexe em uma parte enquanto o conjunto é excluído. */
	private void excluirDuranteAlteracaoDeUmaParte(Serializable raiz, Serializable campo, Class<?> controller, String metodo,
			Long id) throws Exception {
		assertTrue(durante(outra -> {
			outra.get(raiz.getClass(), idDe(raiz), LockOptions.UPGRADE);
			outra.persist(campo);
		}, controller, metodo, id).sucesso());
		assertEquals("Nenhum campo fica ativo em " + metodo, 0, ativos(campo.getClass()));
	}

	private static Long idDe(Serializable entidade) {
		return ((SimpleLogicalDeletableEntity) entidade).getId();
	}

	@Test
	public void excluirOConjuntoEsperaPelaAlteracaoDeUmaParte() throws Exception {
		Policy politica = massa.um(Policy.class);
		PlanRisk plano = massa.um(PlanRisk.class);
		massa.um(SubItem.class);
		massa.um(PlanRiskSubItem.class);
		excluirDuranteAlteracaoDeUmaParte(politica, massa.novo(FieldSubItem.class), ItemController.class, "deleteItem",
				massa.um(Item.class).getId());
		excluirDuranteAlteracaoDeUmaParte(plano, massa.novo(PlanRiskSubItemField.class), PlanRiskItemController.class,
				"deletePlanRiskItem", massa.um(PlanRiskItem.class).getId());
	}

	@Test
	public void excluirOPlanoOuAPoliticaEsperaPelaAlteracaoDeUmItem() throws Exception {
		massa.um(PlanRiskItem.class);
		excluirDuranteAlteracaoDeUmaParte(massa.um(PlanRisk.class), massa.novo(PlanRiskItemField.class),
				PlanRiskController.class, "deletePlanRisk", massa.um(PlanRisk.class).getId());
		massa.um(Item.class);
		excluirDuranteAlteracaoDeUmaParte(massa.um(Policy.class), massa.novo(FieldItem.class), PolicyController.class,
				"deletePolicy", massa.um(Policy.class).getId());
	}

	private void assertEspera(Class<? extends Serializable> raiz, Class<?> controller, String metodo, Object... pedido) throws Exception {
		Long id = idDe(massa.um(raiz));
		Resposta resposta = durante(outra -> outra.get(raiz, id, LockOptions.UPGRADE), controller, metodo, pedido);
		assertTrue(metodo + ": " + resposta, resposta.sucesso());
	}

	/** Assim, quem exclui a política ou o plano sempre vê todas as partes. */
	@Test
	public void todaAlteracaoEsperaPeloConjunto() throws Exception {
		Item item = massa.um(Item.class);
		item.setFieldItem(new ArrayList<>());
		SubItem subitem = massa.um(SubItem.class);
		subitem.setFieldSubItem(new ArrayList<>());
		assertEspera(Policy.class, ItemController.class, "saveItem", massa.novo(Item.class));
		assertEspera(Policy.class, ItemController.class, "saveSubitem", massa.novo(SubItem.class));
		assertEspera(Policy.class, ItemController.class, "updateItem", item);
		assertEspera(Policy.class, ItemController.class, "updateSubitem", subitem);
		assertEspera(Policy.class, ItemController.class, "deleteSubitem", subitem.getId());
		assertEspera(Policy.class, ItemController.class, "deleteItem", item.getId());

		PlanRiskItem doPlano = massa.um(PlanRiskItem.class);
		doPlano.setPlanRiskItemField(new ArrayList<>());
		PlanRiskSubItem subitemDoPlano = massa.um(PlanRiskSubItem.class);
		subitemDoPlano.setPlanRiskSubItemField(new ArrayList<>());
		PlanRiskItem novo = massa.novo(PlanRiskItem.class);
		novo.setPlanRiskItemField(new ArrayList<>());
		PlanRiskSubItem novoSubitem = massa.novo(PlanRiskSubItem.class);
		novoSubitem.setPlanRiskSubItemField(new ArrayList<>());
		assertEspera(PlanRisk.class, PlanRiskItemController.class, "saveItem", novo);
		assertEspera(PlanRisk.class, PlanRiskItemController.class, "saveSubItem", novoSubitem);
		assertEspera(PlanRisk.class, PlanRiskItemController.class, "updatePlanRiskItem", doPlano);
		assertEspera(PlanRisk.class, PlanRiskItemController.class, "updatePlanRiskSubItem", subitemDoPlano);
		assertEspera(PlanRisk.class, PlanRiskItemController.class, "duplicateItem", new ArrayList<>(), massa.um(PlanRisk.class));
		assertEspera(PlanRisk.class, PlanRiskItemController.class, "deletePlanRiskSubItem", subitemDoPlano.getId());
		assertEspera(PlanRisk.class, PlanRiskItemController.class, "deletePlanRiskItem", doPlano.getId());
	}

	private static <T extends Serializable> PaginatedList<T> nenhum() {
		return new PaginatedList<>(new ArrayList<>(), 0L);
	}

	private static Risk semVinculos(Risk risco) {
		risco.setActivities(nenhum());
		risco.setProcesses(nenhum());
		risco.setStrategies(nenhum());
		return risco;
	}

	private void assertEsperaPeloRisco(Class<? extends Serializable> tipo, String atualizar) throws Exception {
		Long risco = massa.um(Risk.class).getId();
		Method salvar = RiskController.class.getMethod("save", tipo);
		Serializable novo = massa.novo(tipo);
		assertTrue(tipo.getSimpleName(), durante(outra -> outra.get(Risk.class, risco, LockOptions.UPGRADE),
				() -> cenario.executar(salvar, novo)).sucesso());
		assertEspera(Risk.class, RiskController.class, atualizar, massa.um(tipo));
		Serializable tardio = massa.novo(tipo);
		long antes = ativos(tipo);
		assertEquals(400, durante(outra -> outra.get(Risk.class, risco, LockOptions.UPGRADE).setDeleted(true),
				() -> cenario.executar(salvar, tardio)).status());
		assertEquals(antes, ativos(tipo));
		assertTrue("Continua excluído", cenario.dao().exists(risco, Risk.class).isDeleted());
		cenario.novaRequisicao();
		Risk ativo = cenario.dao().exists(risco, Risk.class);
		ativo.setDeleted(false);
		cenario.salvar(ativo);
	}

	@Test
	public void tudoQueFazParteDeUmRiscoEsperaPorEle() throws Exception {
		massa.com("Monitor.probability", "Baixa").com("Monitor.impact", "Pequeno").com("Incident.type", 1).um(RiskLevel.class);
		assertEsperaPeloRisco(Monitor.class, "updateMonitor");
		assertEsperaPeloRisco(Incident.class, "updateIncident");
		assertEsperaPeloRisco(PreventiveAction.class, "updateAction");
		assertEsperaPeloRisco(Contingency.class, "updateContingency");
		assertEspera(Risk.class, RiskController.class, "updateRisk", semVinculos(massa.um(Risk.class)));
		assertEspera(Unit.class, RiskController.class, "updateRisk", semVinculos(massa.um(Risk.class)));
		assertEspera(PlanRisk.class, RiskController.class, "updateRisk", semVinculos(massa.um(Risk.class)));
		excluirDuranteAlteracaoDeUmaParte(massa.um(Risk.class), massa.novo(Monitor.class), RiskController.class, "deleteRisk",
				massa.um(Risk.class).getId());
	}

	@Test
	public void planosUnidadesEProcessosEsperamPeloConjunto() throws Exception {
		massa.um(RiskLevel.class);
		Unit unidade = massa.um(Unit.class);
		assertEspera(Policy.class, PlanRiskController.class, "savePlan", massa.novo(PlanRisk.class));
		assertEspera(PlanRisk.class, PlanRiskController.class, "editPlanRisk", massa.um(PlanRisk.class));
		assertEspera(Policy.class, PlanRiskController.class, "editPlanRisk", massa.um(PlanRisk.class));
		assertEspera(PlanRisk.class, UnitController.class, "save", massa.novo(Unit.class));
		Unit subunidade = massa.novo(Unit.class);
		subunidade.setParent(unidade);
		assertEspera(PlanRisk.class, UnitController.class, "saveSub", subunidade);
		assertEspera(PlanRisk.class, UnitController.class, "updateUnit", unidade);
		assertEspera(PlanRisk.class, UnitController.class, "duplicateUnit", Arrays.asList(unidade), massa.um(PlanRisk.class));
		Method salvarRisco = RiskController.class.getMethod("save", Risk.class);
		Long plano = massa.um(PlanRisk.class).getId();
		Risk novoRisco = semVinculos(massa.novo(Risk.class));
		Resposta salvo = durante(outra -> outra.get(PlanRisk.class, plano, LockOptions.UPGRADE),
				() -> cenario.executar(salvarRisco, novoRisco));
		assertTrue(salvo.toString(), salvo.sucesso());

		Process processo = massa.novo(Process.class);
		processo.setUnit(unidade);
		processo.setRelatedUnits(new ArrayList<>());
		assertEspera(PlanRisk.class, ProcessController.class, "saveProcess", processo);
		assertEspera(PlanRisk.class, ProcessController.class, "updateProcess", processo);
		Unit relacionada = cenario.salvar(massa.novo(Unit.class));
		processo.setRelatedUnits(Arrays.asList(relacionada));
		assertTrue(durante(outra -> outra.get(Unit.class, relacionada.getId(), LockOptions.UPGRADE), ProcessController.class,
				"updateProcess", processo).sucesso());
		assertEspera(PlanRisk.class, ProcessController.class, "deleteProcesses", processo.getId());
		Unit vazia = cenario.salvar(massa.novo(Unit.class));
		assertEspera(PlanRisk.class, UnitController.class, "deleteUnit", vazia.getId());
		PlanRisk outroPlano = cenario.salvar(massa.novo(PlanRisk.class));
		Unit doOutro = massa.novo(Unit.class);
		doOutro.setPlanRisk(outroPlano);
		cenario.salvar(doOutro);
		Risk risco = massa.novo(Risk.class);
		risco.setUnit(doOutro);
		assertEquals("Outra pessoa colocou um risco na unidade", 400, durante(outra -> {
			outra.get(Unit.class, doOutro.getId(), LockOptions.UPGRADE);
			outra.persist(risco);
		}, PlanRiskController.class, "deletePlanRisk", outroPlano.getId()).status());
		cenario.novaRequisicao();
		assertFalse(cenario.dao().exists(doOutro.getId(), Unit.class).isDeleted());

		PlanRisk comProcesso = cenario.salvar(massa.novo(PlanRisk.class));
		Unit ligada = massa.novo(Unit.class);
		ligada.setPlanRisk(comProcesso);
		cenario.salvar(ligada);
		ProcessUnit vinculo = new ProcessUnit();
		vinculo.setUnit(ligada);
		vinculo.setProcess(cenario.salvar(massa.novo(Process.class)));
		assertTrue("Outra pessoa ligou um processo à unidade", durante(outra -> {
			outra.get(Unit.class, ligada.getId(), LockOptions.UPGRADE);
			outra.persist(vinculo);
		}, PlanRiskController.class, "deletePlanRisk", comProcesso.getId()).sucesso());
		cenario.novaRequisicao();
		assertTrue(cenario.dao().exists(vinculo.getId(), ProcessUnit.class).isDeleted());
	}

	/** Um processo pode ligar unidades de vários planos. Os planos vêm antes, sempre na mesma ordem. */
	@Test
	public void processoEOsPlanosDasUnidadesNuncaEsperamUmPeloOutro() throws Exception {
		Long primeiro = massa.um(PlanRisk.class).getId();
		Unit doPrimeiro = massa.um(Unit.class);
		PlanRisk segundo = cenario.salvar(massa.novo(PlanRisk.class));
		Unit criadora = massa.novo(Unit.class);
		criadora.setPlanRisk(segundo);
		cenario.salvar(criadora);
		Process processo = massa.novo(Process.class);
		processo.setUnit(criadora);
		processo.setUnitCreator(criadora);
		processo.setRelatedUnits(new ArrayList<>(Arrays.asList(doPrimeiro)));
		assertNaoEsperamEmCirculo(primeiro, segundo.getId(), "saveProcess", processo);
		assertNaoEsperamEmCirculo(primeiro, segundo.getId(), "updateProcess", processo);
		processo.setRelatedUnits(new ArrayList<>());
		assertNaoEsperamEmCirculo(primeiro, segundo.getId(), "updateProcess", processo);
		processo.setRelatedUnits(new ArrayList<>(Arrays.asList(doPrimeiro)));
		assertTrue(cenario.executar(ProcessController.class, "updateProcess", processo).sucesso());
		assertNaoEsperamEmCirculo(primeiro, segundo.getId(), "deleteProcesses", processo.getId());
	}

	private void assertNaoEsperamEmCirculo(Long primeiro, Long segundo, String metodo, Object pedido) throws Exception {
		Resposta resposta = durante(outra -> outra.get(PlanRisk.class, primeiro, LockOptions.UPGRADE), outra -> {
			outra.get(PlanRisk.class, segundo, LockOptions.UPGRADE);
			outra.createQuery("from " + Unit.class.getName(), Unit.class).setLockMode(LockModeType.PESSIMISTIC_WRITE).list();
		}, () -> cenario.executar(ProcessController.class, metodo, pedido));
		assertTrue(metodo + ": " + resposta, resposta.sucesso());
	}

	@Test
	public void copiaDoPdiBloqueiaOsElementosOrcamentariosNaOrdem() throws Exception {
		massa.com("Attribute.type", BudgetField.class.getCanonicalName()).um(Attribute.class);
		BudgetElement primeiro = massa.um(BudgetElement.class);
		BudgetElement segundo = cenario.salvar(massa.novo(BudgetElement.class));
		for (BudgetElement elemento : new BudgetElement[] { segundo, primeiro }) {
			Budget orcamento = massa.novo(Budget.class);
			orcamento.setBudgetElement(elemento);
			cenario.salvar(orcamento);
		}
		PlanMacro copia = massa.novo(PlanMacro.class);
		copia.setId(massa.um(PlanMacro.class).getId());
		Resposta resposta = durante(outra -> outra.get(BudgetElement.class, primeiro.getId(), LockOptions.UPGRADE),
				outra -> {
					outra.get(BudgetElement.class, segundo.getId(), LockOptions.UPGRADE);
					// No MySQL, copiar um orçamento já bloquearia o elemento dele, fora da ordem.
					assertEquals("A cópia ainda não começou", 0, ((Number) outra.createNativeQuery("select count(*) from"
							+ " information_schema.locks where lower(table_name) = '" + PlanMacro.TABLE + "'").uniqueResult()).intValue());
				},
				() -> cenario.executar(PlanController.class, "duplicate", copia, true, true, false, false));
		assertTrue(resposta.toString(), resposta.sucesso());
		assertEquals(4, ativos(Budget.class));
	}

	@Test
	public void editarAPoliticaAoMesmoTempoNaoDuplicaOsGraus() throws Exception {
		RiskLevel grau = massa.um(RiskLevel.class);
		Policy politica = massa.um(Policy.class);
		politica.setLevels(2);
		politica.setRisk_level(new String[][] { { "Leve", "Grave" }, { "0", "1" } });
		RiskLevel daOutra = massa.novo(RiskLevel.class);
		assertTrue(durante(outra -> {
			outra.get(Policy.class, politica.getId(), LockOptions.UPGRADE);
			outra.get(RiskLevel.class, grau.getId()).setDeleted(true);
			outra.persist(daOutra);
		}, PolicyController.class, "Policy", politica).sucesso());
		assertEquals("Só ficam os graus de quem salvou por último", 2, ativos(RiskLevel.class));
	}

	@Test
	public void subunidadeFicaNoPlanoDaUnidadePai() {
		Unit subunidade = massa.novo(Unit.class);
		subunidade.setParent(massa.um(Unit.class));
		subunidade.setPlanRisk(cenario.salvar(massa.novo(PlanRisk.class)));
		assertEquals(400, cenario.executar(UnitController.class, "saveSub", subunidade).status());
		assertEquals(1, ativos(Unit.class));
	}

	@Test
	public void planoNaoFicaEmUmaPoliticaExcluida() {
		PlanRisk plano = massa.um(PlanRisk.class);
		Policy excluida = massa.novo(Policy.class);
		excluida.setDeleted(true);
		cenario.salvar(excluida);
		plano.setPolicy(excluida);
		Resposta resposta = cenario.executar(PlanRiskController.class, "editPlanRisk", plano);
		assertEquals(400, resposta.status());
		assertTrue(resposta.toString(), resposta.corpo().contains("Escolha outra"));
		cenario.novaRequisicao();
		assertEquals(massa.um(Policy.class).getId(), cenario.dao().exists(plano.getId(), PlanRisk.class).getPolicy().getId());
	}

	/** A tela de quem edita ainda mostra o registro que outra pessoa acabou de excluir. */
	@Test
	public void editarNaoReativaOQueFoiExcluido() throws Exception {
		massa.um(RiskLevel.class);
		Policy politica = massa.um(Policy.class);
		politica.setLevels(2);
		politica.setRisk_level(new String[][] { { "Leve", "Grave" }, { "0", "1" } });
		assertEquals(400, durante(outra -> outra.get(Policy.class, politica.getId(), LockOptions.UPGRADE).setDeleted(true),
				PolicyController.class, "Policy", politica).status());
		assertEquals(0, ativos(Policy.class));
		Unit unidade = massa.um(Unit.class);
		assertEquals(400, durante(outra -> outra.get(Unit.class, unidade.getId(), LockOptions.UPGRADE).setDeleted(true),
				UnitController.class, "updateUnit", unidade).status());
		assertEquals(0, ativos(Unit.class));
	}

	@Test
	public void criarDuranteAExclusaoDoConjuntoEhRecusado() throws Exception {
		SubItem subitem = new SubItem();
		subitem.setName("Novo");
		subitem.setItem(massa.um(Item.class));
		assertEquals(400, durante(outra -> {
			outra.get(Policy.class, massa.um(Policy.class).getId(), LockOptions.UPGRADE);
			outra.get(Item.class, massa.um(Item.class).getId()).setDeleted(true);
		}, ItemController.class, "saveSubitem", subitem).status());
		assertEquals(0, ativos(SubItem.class));
		PlanRiskItem item = new PlanRiskItem();
		item.setName("Novo");
		item.setPlanRisk(massa.um(PlanRisk.class));
		item.setPlanRiskItemField(new ArrayList<>());
		assertEquals(400, durante(outra -> outra.get(PlanRisk.class, massa.um(PlanRisk.class).getId(), LockOptions.UPGRADE)
				.setDeleted(true), PlanRiskItemController.class, "saveItem", item).status());
		assertEquals(0, ativos(PlanRiskItem.class));
	}

	@Test
	public void salvarAoMesmoTempoNaoDuplicaOsCampos() throws Exception {
		Item item = massa.um(Item.class);
		Item novoItem = new Item();
		novoItem.setId(item.getId());
		novoItem.setName("novo");
		novoItem.setFieldItem(new ArrayList<>(Arrays.asList(campo("meu"))));
		salvarDuranteOutraAlteracao(item, massa.novo(FieldItem.class), ItemController.class, "updateItem", novoItem);

		SubItem subitem = massa.um(SubItem.class);
		SubItem novoSubitem = new SubItem();
		novoSubitem.setId(subitem.getId());
		novoSubitem.setName("novo");
		FieldSubItem meu = new FieldSubItem();
		meu.setValue("meu");
		meu.setText(true);
		novoSubitem.setFieldSubItem(new ArrayList<>(Arrays.asList(meu)));
		salvarDuranteOutraAlteracao(subitem, massa.novo(FieldSubItem.class), ItemController.class, "updateSubitem", novoSubitem);

		PlanRiskItem doPlano = massa.um(PlanRiskItem.class);
		PlanRiskItem novoDoPlano = new PlanRiskItem();
		novoDoPlano.setId(doPlano.getId());
		novoDoPlano.setName("novo");
		novoDoPlano.setPlanRiskItemField(new ArrayList<>(Arrays.asList(campoDoPlano("meu"))));
		salvarDuranteOutraAlteracao(doPlano, massa.novo(PlanRiskItemField.class), PlanRiskItemController.class,
				"updatePlanRiskItem", novoDoPlano);

		PlanRiskSubItem subitemDoPlano = massa.um(PlanRiskSubItem.class);
		PlanRiskSubItem novoSubitemDoPlano = new PlanRiskSubItem();
		novoSubitemDoPlano.setId(subitemDoPlano.getId());
		novoSubitemDoPlano.setName("novo");
		PlanRiskSubItemField meuDoPlano = new PlanRiskSubItemField();
		meuDoPlano.setName("meu");
		meuDoPlano.setText(true);
		novoSubitemDoPlano.setPlanRiskSubItemField(new ArrayList<>(Arrays.asList(meuDoPlano)));
		salvarDuranteOutraAlteracao(subitemDoPlano, massa.novo(PlanRiskSubItemField.class), PlanRiskItemController.class,
				"updatePlanRiskSubItem", novoSubitemDoPlano);
	}
}
