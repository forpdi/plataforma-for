package org.forpdi.system.factory;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.io.Serializable;
import java.util.List;

import org.forpdi.core.company.Company;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.planning.attribute.Attribute;
import org.forpdi.planning.attribute.AttributeInstance;
import org.forpdi.planning.attribute.types.ScheduleField;
import org.forpdi.planning.attribute.types.SelectField;
import org.forpdi.planning.fields.OptionsField;
import org.forpdi.planning.fields.schedule.Schedule;
import org.forpdi.planning.fields.schedule.ScheduleInstance;
import org.forpdi.planning.fields.schedule.ScheduleValues;
import org.forpdi.planning.fields.table.TableFields;
import org.forpdi.planning.fields.table.TableStructure;
import org.forpdi.planning.fields.table.TableValues;
import org.forpdi.planning.plan.Plan;
import org.forpdi.planning.plan.PlanController;
import org.forpdi.planning.plan.PlanMacro;
import org.forpdi.planning.structure.Structure;
import org.forpdi.planning.structure.StructureController;
import org.forpdi.planning.structure.StructureLevel;
import org.forpdi.planning.structure.StructureLevelInstance;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.forpdi.testes.Resposta;
import org.hibernate.criterion.Order;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

public class SharedStructuresTest {

	@Rule
	public Cenario cenario = new Cenario();

	private Company a;
	private Company b;
	private User deA;
	private User deB;
	private Massa daA;
	private Massa daB;

	@Before
	public void preparar() {
		a = cenario.instituicao("A");
		b = cenario.instituicao("B");
		deA = cenario.membro("a@a.edu.br", a, AccessLevels.MANAGER);
		deB = cenario.membro("b@b.edu.br", b, AccessLevels.MANAGER);
		cenario.dominio(a, "a.edu.br");
		daA = new Massa(cenario, a, deA).com("AttributeInstance.value", "de A");
		daB = new Massa(cenario, b, deB).com("AttributeInstance.value", "de B").com("Plan.structure", daA.um(Structure.class))
				.com("StructureLevelInstance.level", daA.um(StructureLevel.class)).com("AttributeInstance.attribute", daA.um(Attribute.class));
	}

	private void iniciar() {
		cenario.novaRequisicao();
		new SharedStructures(cenario.dao()).separate();
		cenario.novaRequisicao();
	}

	private Attribute campo(String tipo) {
		Attribute campo = daA.novo(Attribute.class);
		campo.setType(tipo);
		return cenario.salvar(campo);
	}

	private void opcao(Long campo, Long coluna, String texto, boolean deDocumento) {
		OptionsField opcao = new OptionsField();
		opcao.setAttributeId(campo);
		opcao.setColumnId(coluna);
		opcao.setLabel(texto);
		opcao.setDocument(deDocumento);
		cenario.salvar(opcao);
	}

	private Resposta atributos(User pessoa, StructureLevelInstance nivel) {
		return cenario.como(pessoa).executar(StructureController.class, "retrieveLevelAttributes", nivel.getId());
	}

	private <T extends Serializable> List<T> todos(Class<T> tipo) {
		return cenario.dao().findByCriteria(cenario.dao().newCriteria(tipo).addOrder(Order.asc("id")), tipo);
	}

	private static void assertAbre(Resposta resposta, String... textos) {
		assertTrue(resposta.toString(), resposta.sucesso());
		for (String texto : textos) {
			assertTrue(texto + " em " + resposta, resposta.corpo().contains(texto));
		}
	}

	@Test
	public void cadaInstituicaoFicaComAPropriaEstrutura() {
		Long valorDeA = daA.um(AttributeInstance.class).getId();
		daB.um(AttributeInstance.class);
		StructureLevelInstance nivelDeA = daA.um(StructureLevelInstance.class);
		StructureLevelInstance nivelDeB = daB.um(StructureLevelInstance.class);
		Attribute cronograma = campo(ScheduleField.class.getCanonicalName());
		daA.com("Schedule.attributeId", cronograma.getId()).com("ScheduleValues.value", "linha do cronograma").um(ScheduleValues.class);
		Attribute situacao = campo(SelectField.class.getCanonicalName());
		opcao(situacao.getId(), null, "opção do nível", false);
		opcao(situacao.getId(), null, "opção de documento", true);

		cenario.em(cenario.dominio(b, "b.edu.br"));
		Long pdiDeB = daB.um(PlanMacro.class).getId();
		assertFalse("O isolamento recusa", atributos(deB, nivelDeB).sucesso());
		iniciar();

		assertAbre(cenario.como(deB).executar(PlanController.class, "retrieveMacro", pdiDeB));
		assertAbre(atributos(deB, nivelDeB), "de B", "linha do cronograma", "opção do nível");
		assertFalse("Dados da outra instituição", atributos(deB, nivelDeB).corpo().contains("de A"));
		Structure copia = cenario.dao().exists(daB.um(Plan.class).getId(), Plan.class).getStructure();
		assertEquals(b.getId(), copia.getCompany().getId());
		assertEquals(daA.um(Structure.class).getName(), copia.getName());
		assertNotEquals(daA.um(Structure.class).getId(), copia.getId());
		assertEquals(2, todos(Structure.class).size());
		assertEquals("A opção de documento é de outro campo, com o mesmo número", 3, todos(OptionsField.class).size());

		Plan planoDeA = cenario.dao().exists(daA.um(Plan.class).getId(), Plan.class);
		assertEquals(daA.um(Structure.class).getId(), planoDeA.getStructure().getId());
		assertEquals(daA.um(StructureLevel.class).getId(),
				cenario.dao().exists(nivelDeA.getId(), StructureLevelInstance.class).getLevel().getId());
		assertEquals(daA.um(Attribute.class).getId(),
				cenario.dao().exists(valorDeA, AttributeInstance.class).getAttribute().getId());

		iniciar();
		assertEquals("Só na primeira vez", 2, todos(Structure.class).size());
		assertEquals(2, todos(ScheduleInstance.class).size());
	}

	@Test
	public void aCopiaTemAsPropriasTabelas() {
		daB.um(StructureLevelInstance.class);
		TableValues original = daA.com("TableFields.attributeId", daA.um(Attribute.class).getId()).com("TableValues.value", "célula")
				.um(TableValues.class);
		opcao(daA.um(Attribute.class).getId(), original.getTableStructure().getId(), "opção da coluna", false);
		iniciar();
		TableValues copia = todos(TableValues.class).get(1);
		assertEquals("célula", copia.getValue());
		assertEquals(todos(TableStructure.class).get(1).getId(), copia.getTableStructure().getId());
		assertEquals(todos(TableFields.class).get(1).getId(), copia.getTableInstance().getTableFields().getId());
		assertEquals(todos(TableFields.class).get(1).getId(), copia.getTableStructure().getTableFields().getId());
		assertEquals(todos(Attribute.class).get(1).getId(), todos(TableFields.class).get(1).getAttributeId());
		assertEquals(copia.getTableStructure().getId(), todos(OptionsField.class).get(1).getColumnId());
	}

	@Test
	public void umaEstruturaSemInstituicaoEhCopiadaParaCadaUmaQueUsa() {
		Structure semDono = daA.um(Structure.class);
		semDono.setCompany(null);
		cenario.salvar(semDono);
		daA.um(Plan.class);
		daB.um(Plan.class);
		iniciar();
		List<Structure> estruturas = todos(Structure.class);
		assertEquals(3, estruturas.size());
		for (Massa massa : new Massa[] { daA, daB }) {
			assertEquals(massa.um(Company.class).getId(),
					cenario.dao().exists(massa.um(Plan.class).getId(), Plan.class).getStructure().getCompany().getId());
		}
	}

	@Test
	public void umaFalhaNaoDeixaACopiaPelaMetadeNemImpedeAInicializacao() {
		daB.um(AttributeInstance.class);
		cenario.novaRequisicao();
		cenario.dao().execute(sessao -> sessao.createNativeQuery("alter table " + Plan.TABLE + " add constraint recusa check (structure_id = "
				+ daA.um(Structure.class).getId() + ")").executeUpdate());
		iniciar();
		assertEquals(1, todos(Structure.class).size());
		assertEquals(1, todos(Attribute.class).size());
		assertEquals(daA.um(Attribute.class).getId(), todos(AttributeInstance.class).get(0).getAttribute().getId());
	}
}
