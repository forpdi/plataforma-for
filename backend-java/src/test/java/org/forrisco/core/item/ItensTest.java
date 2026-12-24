package org.forrisco.core.item;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.forpdi.core.company.Company;
import org.forpdi.core.tenancy.Transactions;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.forrisco.core.plan.PlanRisk;
import org.forrisco.core.policy.Policy;
import org.hibernate.criterion.Restrictions;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

import br.com.caelum.vraptor.boilerplate.HibernateDAO;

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
		return cenario.dao().newCriteria(tipo.asSubclass(java.io.Serializable.class))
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
}
