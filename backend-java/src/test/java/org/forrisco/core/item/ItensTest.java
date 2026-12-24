package org.forrisco.core.item;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.LockSupport;

import org.forpdi.core.company.Company;
import org.forpdi.core.tenancy.Transactions;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.forpdi.testes.Resposta;
import org.forrisco.core.plan.PlanRisk;
import org.forrisco.core.policy.Policy;
import org.hibernate.LockOptions;
import org.hibernate.Session;
import org.hibernate.criterion.Restrictions;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

import br.com.caelum.vraptor.boilerplate.HibernateDAO;
import br.com.caelum.vraptor.boilerplate.SimpleLogicalDeletableEntity;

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
		cenario.novaRequisicao();
		Session outra = cenario.factory().openSession();
		outra.beginTransaction();
		alteracao.executar(outra);
		outra.flush();
		AtomicBoolean esperou = new AtomicBoolean();
		Thread gravacao = new Thread(() -> {
			long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
			while (!esperou.get() && System.nanoTime() < limite) {
				esperou.set(((Number) outra.createNativeQuery(
						"select count(*) from information_schema.sessions where blocker_id is not null").uniqueResult()).intValue() > 0);
				LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(5));
			}
			outra.getTransaction().commit();
			outra.close();
		});
		gravacao.start();
		Resposta resposta = cenario.executar(controller, metodo, pedido);
		gravacao.join();
		assertTrue("As duas alterações precisam ocorrer ao mesmo tempo", esperou.get());
		return resposta;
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
