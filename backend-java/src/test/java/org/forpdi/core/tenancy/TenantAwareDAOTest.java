package org.forpdi.core.tenancy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.Serializable;
import java.util.Collections;
import java.util.ArrayList;
import java.util.List;

import org.forpdi.core.company.Company;
import org.forpdi.core.company.CompanyDomain;
import org.forpdi.core.user.User;
import org.forpdi.core.user.UserBS;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.planning.attribute.Attribute;
import org.forpdi.planning.fields.table.TableFields;
import org.forpdi.planning.fields.table.TableInstance;
import org.forpdi.planning.plan.Plan;
import org.forpdi.planning.plan.PlanMacro;
import org.forpdi.planning.structure.StructureLevelInstance;
import org.forpdi.testes.Cenario;
import org.forpdi.planning.fields.schedule.ScheduleInstance;
import org.forpdi.planning.fields.schedule.ScheduleValues;
import org.forpdi.testes.Massa;
import org.forrisco.core.item.FieldItem;
import org.forrisco.core.item.Item;
import org.forrisco.core.policy.Policy;
import org.forrisco.core.unit.Unit;
import org.forrisco.risk.Risk;
import org.hibernate.criterion.Restrictions;
import org.hibernate.metadata.ClassMetadata;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

import br.com.caelum.vraptor.boilerplate.HibernateDAO;

public class TenantAwareDAOTest {

	@Rule
	public Cenario cenario = new Cenario();

	private CompanyDomain dominioA;
	private Massa massaA;
	private Massa massaB;
	private User ana;
	private User bia;

	@Before
	public void preparar() {
		Company a = cenario.instituicao("A");
		Company b = cenario.instituicao("B");
		dominioA = cenario.dominio(a, "a.edu.br");
		cenario.dominio(b, "b.edu.br");
		ana = cenario.membro("ana@a.edu.br", a, AccessLevels.COLABORATOR);
		bia = cenario.membro("bia@b.edu.br", b, AccessLevels.COLABORATOR);
		massaA = new Massa(cenario, a, ana);
		massaB = new Massa(cenario, b, bia);
	}

	private HibernateDAO daoDeA() {
		return cenario.em(dominioA).executarBS(HibernateDAO.class);
	}

	/** Os dados de B precisam existir antes da requisição de A, que não pode gravá-los. */
	private void criarEmB() {
		for (Class<? extends Serializable> tipo : entidadesComDono()) {
			massaB.um(tipo);
		}
	}

	/** Entidades mapeadas com id simples que pertencem a uma instituição. */
	private List<Class<? extends Serializable>> entidadesComDono() {
		List<Class<? extends Serializable>> tipos = new ArrayList<>();
		for (ClassMetadata metadados : cenario.entidades()) {
			Class<?> tipo = metadados.getMappedClass();
			if (TenantOwnership.isOwned(tipo) && !metadados.getIdentifierType().isComponentType()) {
				tipos.add(tipo.asSubclass(Serializable.class));
			}
		}
		return tipos;
	}

	private Serializable id(Object entidade) {
		return cenario.factory().getClassMetadata(entidade.getClass()).getIdentifier(entidade, null);
	}

	@Test
	public void todaEntidadeMapeadaTemDonoDefinido() {
		for (ClassMetadata metadados : cenario.entidades()) {
			Class<?> tipo = metadados.getMappedClass();
			assertTrue(tipo.getName() + " precisa ser registrada em TenantOwnership",
					TenantOwnership.isOwned(tipo) != TenantOwnership.SHARED.contains(tipo));
		}
	}

	@Test
	public void buscaPorIdSoEncontraRegistrosDaInstituicao() {
		int conferidas = 0;
		criarEmB();
		for (Class<? extends Serializable> tipo : entidadesComDono()) {
			Serializable idDeA = id(massaA.um(tipo));
			Serializable idDeB = id(massaB.um(tipo));
			assertNotNull(tipo.getSimpleName(), daoDeA().exists(idDeA, tipo));
			assertNull("Vazou " + tipo.getSimpleName(), daoDeA().exists(idDeB, tipo));
			conferidas++;
		}
		assertTrue("Conferiu " + conferidas, conferidas > 50);
	}

	@Test
	public void consultaSemFiltroFalhaEmVezDeVazar() {
		criarEmB();
		for (Class<? extends Serializable> tipo : entidadesComDono()) {
			HibernateDAO dao = daoDeA();
			try {
				dao.newCriteria(tipo).list();
			} catch (TenantViolationException ex) {
				continue;
			}
			fail("Vazou " + tipo.getSimpleName());
		}
	}

	@Test
	public void registroLigadoPorAtributoNaoMudaDeInstituicao() {
		Long tabela = massaB.um(TableInstance.class).getId();
		Long minha = massaA.um(TableFields.class).getId();
		HibernateDAO dao = daoDeA();
		try {
			TableInstance alheia = (TableInstance) dao.newCriteria(TableInstance.class)
					.add(Restrictions.eq("id", tabela)).uniqueResult();
			alheia.setTableFields(dao.exists(minha, TableFields.class));
			dao.persist(alheia);
			fail("Tomou a tabela de outra instituição");
		} catch (TenantViolationException ex) {
			cenario.novaRequisicao();
			assertEquals(massaB.um(TableFields.class).getId(),
					cenario.dao().exists(tabela, TableInstance.class).getTableFields().getId());
		}
	}

	@Test
	public void gravacaoNaoAceitaReferenciaAlheia() {
		criarEmB();
		assertGravacaoRecusada(massaA.com("Plan.parent", referencia(new PlanMacro(), massaB.um(PlanMacro.class).getId()))
				.novo(Plan.class));
		assertGravacaoRecusada(new Massa(cenario, massaA.um(Company.class), ana)
				.com("Risk.unit", referencia(new Unit(), massaB.um(Unit.class).getId())).novo(Risk.class));
		assertGravacaoRecusada(new Massa(cenario, massaA.um(Company.class), ana).com("Unit.user", bia).novo(Unit.class));
		assertGravacaoRecusada(new Massa(cenario, massaA.um(Company.class), ana)
				.com("PlanMacro.company", massaB.um(Company.class)).novo(PlanMacro.class));
		assertGravacaoRecusada(new Massa(cenario, massaA.um(Company.class), ana)
				.com("StructureLevelInstance.parent", massaB.um(StructureLevelInstance.class).getId())
				.novo(StructureLevelInstance.class));
	}

	private static <E extends br.com.caelum.vraptor.boilerplate.SimpleLogicalDeletableEntity> E referencia(E stub, Long id) {
		stub.setId(id);
		return stub;
	}

	private void assertGravacaoRecusada(Serializable entidade) {
		HibernateDAO dao = daoDeA();
		try {
			dao.persist(entidade);
		} catch (TenantViolationException ex) {
			return;
		}
		fail("Gravou " + entidade.getClass().getSimpleName() + " com referência a outra instituição");
	}

	@Test
	public void gravacaoAceitaReferenciaSoComOIdDentroDaInstituicao() {
		PlanMacro macro = referencia(new PlanMacro(), massaA.um(PlanMacro.class).getId());
		Plan plano = massaA.com("Plan.parent", macro).novo(Plan.class);
		daoDeA().persist(plano);
		cenario.novaRequisicao();
		assertEquals(macro.getId(), cenario.dao().exists(plano.getId(), Plan.class).getParent().getId());
	}

	@Test
	public void alteracaoEmRegistroCarregadoTambemEhConferida() {
		Long alheia = massaB.um(Unit.class).getId();
		Long meuRisco = massaA.um(Risk.class).getId();
		Attribute outro = massaA.um(Attribute.class);

		HibernateDAO dao = daoDeA();
		Risk risco = dao.exists(meuRisco, Risk.class);
		risco.setUnit(referencia(new Unit(), alheia));
		try {
			// O commit deste registro gravaria também o risco alterado acima.
			dao.persist(dao.exists(outro.getId(), Attribute.class));
		} catch (TenantViolationException ex) {
			return;
		}
		fail("O risco foi movido para uma unidade de outra instituição");
	}

	@Test
	public void transacaoCompostaTambemEhConferidaEDesfeita() {
		Unit alheia = referencia(new Unit(), massaB.um(Unit.class).getId());
		PlanMacro valido = massaA.novo(PlanMacro.class);
		valido.setName("não deve ficar gravado");
		Risk invalido = massaA.com("Risk.unit", alheia).novo(Risk.class);
		try {
			daoDeA().execute(session -> {
				session.persist(valido);
				session.persist(invalido);
			});
			fail("Gravou um risco em unidade de outra instituição");
		} catch (TenantViolationException ex) {
			cenario.novaRequisicao();
			assertTrue("A transação foi desfeita", cenario.dao().newCriteria(PlanMacro.class)
					.add(Restrictions.eq("name", "não deve ficar gravado")).list().isEmpty());
		}
	}

	@Test
	public void gravacaoEmCascataTambemEhConferida() {
		Long cronogramaDeB = massaB.um(ScheduleInstance.class).getId();
		Long valorDeB = massaB.um(ScheduleValues.class).getId();

		ScheduleValues novo = massaA.com("ScheduleValues.scheduleInstance", referencia(new ScheduleInstance(), cronogramaDeB))
				.novo(ScheduleValues.class);
		assertCascataRecusada(novo);
		ScheduleValues existente = referencia(massaA.novo(ScheduleValues.class), valorDeB);
		existente.setValue("alterado por A");
		assertCascataRecusada(existente);

		assertEquals(1, cenario.dao().newCriteria(ScheduleValues.class)
				.add(Restrictions.eq("scheduleInstance.id", cronogramaDeB)).list().size());
		assertNotEquals("alterado por A", cenario.dao().exists(valorDeB, ScheduleValues.class).getValue());
	}

	private void assertCascataRecusada(ScheduleValues valor) {
		ScheduleInstance pai = massaA.novo(ScheduleInstance.class);
		pai.setScheduleValues(new ArrayList<>(Collections.singletonList(valor)));
		try {
			daoDeA().persist(pai);
		} catch (RuntimeException ex) {
			cenario.novaRequisicao();
			return;
		}
		fail("Gravou um valor de cronograma de outra instituição");
	}

	@Test
	public void responsavelDeOutraInstituicaoNaoEhExposto() {
		UserBS users = cenario.em(dominioA).executarBS(UserBS.class);
		assertNull(users.existsByUser(bia.getId()));
		assertEquals("-", users.nameOf(bia.getId().toString()));
		assertEquals(ana.getName(), users.nameOf(ana.getId().toString()));
	}

	@Test
	public void semInstituicaoNaoHaRegistrosAcessiveis() {
		Long id = massaA.um(PlanMacro.class).getId();
		assertNull(cenario.em(null).executarBS(HibernateDAO.class).exists(id, PlanMacro.class));
	}

	private static Item itemDa(Long politica) {
		Policy referencia = new Policy();
		referencia.setId(politica);
		Item item = new Item();
		item.setName("Item");
		item.setPolicy(referencia);
		return item;
	}

	private static FieldItem campoDe(Item item) {
		FieldItem campo = new FieldItem();
		campo.setName("Campo");
		campo.setValue("x");
		campo.setItem(item);
		return campo;
	}

	/** O JSON só traz o id do registro acima, e o campo novo aponta para um item também novo. */
	@Test
	public void filhoDeUmRegistroNovoEhConferidoPelaInclusaoDele() {
		Long deA = massaA.um(Policy.class).getId();
		Long deB = massaB.um(Policy.class).getId();
		HibernateDAO dao = daoDeA();
		Item item = itemDa(deA);
		dao.persist(item);
		dao.persist(campoDe(item));
		assertRecusa(() -> daoDeA().persist(itemDa(deB)));
		assertRecusa(() -> daoDeA().persist(campoDe(itemDa(deA)))); // o item nunca foi incluído
		assertRecusa(() -> {
			HibernateDAO outro = daoDeA();
			Item trocado = itemDa(deA);
			outro.persist(trocado);
			trocado.setPolicy(itemDa(deB).getPolicy());
			outro.persist(campoDe(trocado));
		});
		cenario.novaRequisicao();
		assertEquals(2, cenario.dao().newCriteria(Item.class).list().size());
		assertEquals(1, cenario.dao().newCriteria(FieldItem.class).list().size());
	}

	private static void assertRecusa(Runnable gravacao) {
		try {
			gravacao.run();
		} catch (RuntimeException esperada) {
			return;
		}
		fail("Deveria recusar");
	}
}
