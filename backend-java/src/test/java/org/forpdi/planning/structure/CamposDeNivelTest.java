package org.forpdi.planning.structure;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Collections;
import java.util.stream.Collectors;

import org.forpdi.planning.attribute.types.TableField;
import org.forpdi.planning.attribute.types.ScheduleField;
import org.forpdi.core.company.Company;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.planning.attribute.AggregateIndicator;
import org.forpdi.planning.attribute.Attribute;
import org.forpdi.planning.attribute.AttributeInstance;
import org.forpdi.planning.attribute.types.NumberField;
import org.forpdi.planning.attribute.types.ResponsibleField;
import org.forpdi.planning.attribute.types.enums.FormatValue;
import org.forpdi.planning.fields.FieldsController;
import org.forpdi.planning.fields.actionplan.ActionPlan;
import org.forpdi.planning.fields.schedule.ScheduleInstance;
import org.forpdi.planning.fields.schedule.ScheduleStructure;
import org.forpdi.planning.fields.schedule.ScheduleValues;
import org.forpdi.planning.fields.table.TableInstance;
import org.forpdi.planning.plan.Plan;
import org.forpdi.planning.plan.PlanMacro;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.forpdi.testes.Resposta;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

public class CamposDeNivelTest {

	@Rule
	public Cenario cenario = new Cenario();

	private Company a;
	private Massa massa;

	@Before
	public void preparar() {
		a = cenario.instituicao("A");
		User gerente = cenario.membro("gerente@a.edu.br", a, AccessLevels.MANAGER);
		massa = new Massa(cenario, a, gerente);
		cenario.em(cenario.dominio(a, "a.edu.br")).como(gerente);
	}

	/** O texto era trocado no próprio registro e ia para o banco como "1.000", que a tabela de metas lia como 1. */
	@Test
	public void mostrarUmNumeroNaoMudaOTextoGravado() {
		massa.com("Attribute.type", NumberField.class.getCanonicalName()).com("AttributeInstance.value", "1000")
				.com("AttributeInstance.valueAsNumber", 1000.0);
		Long gravado = massa.um(AttributeInstance.class).getId();
		cenario.novaRequisicao();
		StructureBS bs = cenario.executarBS(StructureBS.class);
		StructureLevelInstance nivel = bs.retrieveLevelInstance(massa.um(StructureLevelInstance.class).getId());
		AttributeInstance mostrado = bs.setAttributesInstances(nivel, bs.retrieveLevelAttributes(nivel.getLevel())).get(0).getAttributeInstance();
		assertEquals("1.000", mostrado.getValue());
		assertEquals(gravado, mostrado.getId());
		assertEquals(1000, mostrado.getValueAsNumber(), 0);
		nivel.setName("Outro nome");
		bs.persist(nivel);
		cenario.novaRequisicao();
		assertEquals("1000", cenario.dao().exists(gravado, AttributeInstance.class).getValue());
	}

	@Test
	public void indicadoresDePdisExcluidosNaoSaoOferecidos() {
		massa.com("StructureLevel.indicator", true);
		StructureLevelInstance emUso = massa.um(StructureLevelInstance.class);
		PlanMacro pdiExcluido = massa.novo(PlanMacro.class);
		pdiExcluido.setDeleted(true);
		Plan doExcluido = massa.novo(Plan.class);
		doExcluido.setParent(cenario.salvar(pdiExcluido));
		Plan planoExcluido = massa.novo(Plan.class);
		planoExcluido.setDeleted(true);
		for (Plan plano : new Plan[] { doExcluido, planoExcluido }) {
			StructureLevelInstance nivel = massa.novo(StructureLevelInstance.class);
			nivel.setPlan(cenario.salvar(plano));
			cenario.salvar(nivel);
		}
		assertEquals(Collections.singletonList(emUso.getId()), cenario.executarBS(StructureBS.class).listIndicators().getList().stream()
				.map(StructureLevelInstance::getId).collect(Collectors.toList()));
	}

	/** A tela usa esses dados para saber de qual cronograma ou tabela é a resposta, e de qual coluna é cada valor. */
	@Test
	public void respostaDeUmaLinhaDizDeOndeElaEh() {
		ScheduleStructure coluna = massa.um(ScheduleStructure.class);
		ScheduleValues valor = new ScheduleValues();
		valor.setScheduleStructure(coluna);
		valor.setValue("Sala 1");
		ScheduleInstance linha = new ScheduleInstance();
		linha.setDescription("Reunião");
		linha.setScheduleValues(Collections.singletonList(valor));
		String cronograma = "\"scheduleId\":" + coluna.getSchedule().getId();
		Resposta salva = cenario.executar(FieldsController.class, "saveSchedule", linha, coluna.getSchedule().getId(), "01/02/2026", "02/02/2026", null);
		assertContem(salva, cronograma, "\"deleted\":false", "\"scheduleStructure\":{");
		cenario.novaRequisicao();
		Long id = cenario.dao().findByCriteria(cenario.dao().newCriteria(ScheduleInstance.class), ScheduleInstance.class).get(0).getId();
		assertContem(cenario.executar(FieldsController.class, "deleteScheduleInstance", id), cronograma, "\"deleted\":true");

		TableInstance daTabela = massa.um(TableInstance.class);
		assertContem(cenario.executar(FieldsController.class, "deleteTableInstance", daTabela.getId()),
				"\"tableFieldsId\":" + daTabela.getTableFields().getId(), "\"deleted\":true");
	}

	/** Nas versões anteriores, as linhas apareciam em todos os níveis do tipo. As que já existem continuam assim. */
	@Test
	public void aLinhaNovaSoApareceNoNivelEmQueFoiCriada() {
		Long[] niveis = { massa.um(StructureLevelInstance.class).getId(), cenario.salvar(massa.novo(StructureLevelInstance.class)).getId() };
		Attribute[] campos = new Attribute[2];
		for (int i = 0; i < 2; i++) {
			campos[i] = massa.novo(Attribute.class);
			campos[i].setType((i == 0 ? ScheduleField.class : TableField.class).getCanonicalName());
			cenario.salvar(campos[i]);
		}
		massa.com("Schedule.attributeId", campos[0].getId()).com("TableFields.attributeId", campos[1].getId());
		ScheduleInstance cronogramaAntigo = massa.um(ScheduleInstance.class);
		TableInstance tabelaAntiga = massa.um(TableInstance.class);
		ScheduleInstance linha = new ScheduleInstance();
		linha.setDescription("Só do primeiro");
		linha.setScheduleValues(Collections.emptyList());
		TableInstance daTabela = new TableInstance();
		daTabela.setTableValues(Collections.emptyList());
		assertTrue(cenario.executar(FieldsController.class, "saveSchedule", linha, cronogramaAntigo.getSchedule().getId(), "01/02/2026", "02/02/2026", niveis[0]).sucesso());
		assertTrue(cenario.executar(FieldsController.class, "saveTableFields", daTabela, tabelaAntiga.getTableFields().getId(), niveis[0]).sucesso());
		cenario.novaRequisicao();
		StructureBS bs = cenario.executarBS(StructureBS.class);
		for (int i = 0; i < 2; i++) { // na mesma requisição, um nível não pode mudar o que o outro mostra
			StructureLevelInstance nivel = bs.retrieveLevelInstance(niveis[i]);
			for (Attribute campo : bs.setAttributesInstances(nivel, bs.retrieveLevelAttributes(nivel.getLevel()))) {
				if (campo.getSchedule() != null) {
					assertEquals("Cronograma, nível " + i, 2 - i, campo.getSchedule().getScheduleInstances().size());
				} else if (campo.getTableFields() != null) {
					assertEquals("Tabela, nível " + i, 2 - i, campo.getTableFields().getTableInstances().size());
				}
			}
		}
		cenario.novaRequisicao();
		linha.setScheduleValues(Collections.emptyList());
		assertTrue(cenario.executar(FieldsController.class, "saveSchedule", linha, cronogramaAntigo.getSchedule().getId(), "01/02/2026", "02/02/2026", niveis[1]).sucesso());
		cenario.novaRequisicao();
		java.util.List<ScheduleInstance> linhas = cenario.dao().findByCriteria(cenario.dao().newCriteria(ScheduleInstance.class)
				.add(org.hibernate.criterion.Restrictions.isNotNull("levelInstanceId")), ScheduleInstance.class);
		assertEquals("A numeração não pula as linhas de outro nível", linhas.get(0).getNumber(), linhas.get(1).getNumber());
		StructureLevelInstance excluido = cenario.dao().exists(niveis[1], StructureLevelInstance.class);
		excluido.setDeleted(true);
		cenario.salvar(excluido);
		assertEquals(400, cenario.executar(FieldsController.class, "saveTableFields", daTabela, tabelaAntiga.getTableFields().getId(), niveis[1]).status());
	}

	private static void assertContem(Resposta resposta, String... textos) {
		assertTrue(resposta.toString(), resposta.sucesso());
		for (String texto : textos) {
			assertTrue(texto + " em " + resposta, resposta.corpo().contains(texto));
		}
	}

	@Test
	public void oResponsavelTemDeParticiparDaInstituicao() {
		Attribute campo = massa.novo(Attribute.class);
		campo.setType(ResponsibleField.class.getCanonicalName());
		cenario.salvar(campo);
		User deFora = cenario.membro("fora@b.edu.br", cenario.instituicao("B"), AccessLevels.COLABORATOR);
		User saiu = cenario.usuario("saiu@a.edu.br", AccessLevels.NONE);
		AttributeInstance gravado = massa.novo(AttributeInstance.class);
		gravado.setAttribute(campo);
		gravado.setValue(saiu.getId().toString());
		cenario.salvar(gravado);
		StructureLevelInstance nivel = massa.um(StructureLevelInstance.class);
		for (Object[] caso : new Object[][] { { deFora, false }, { saiu, true }, { massa.um(User.class), true } }) {
			String json = String.format("{\"levelInstance\":{\"id\":%s,\"name\":\"Nível\",\"aggregate\":false,\"level\":{\"id\":%s,\"attributes\":"
					+ "[{\"id\":%s,\"attributeInstance\":{\"value\":\"%s\"}}]}}}", nivel.getId(), nivel.getLevel().getId(), campo.getId(), ((User) caso[0]).getId());
			cenario.novaRequisicao();
			Resposta resposta = cenario.enviarJson(StructureController.class, "saveLevelAttributesInstance", json);
			assertEquals(resposta.toString(), caso[1], resposta.sucesso());
		}
		cenario.novaRequisicao();
		Resposta geracao = cenario.executar(StructureController.class, "goalsGenerate", nivel.getId(), "Meta", deFora.getId().toString(), "", 1.0, 1.0, 1.0);
		assertTrue(geracao.toString(), geracao.corpo().contains("não participa desta instituição"));
	}

	/** O pedido inteiro é conferido antes: uma recusa não pode deixar o nível gravado pela metade. */
	@Test
	public void umaRecusaNaoGravaPartesDoNivel() {
		massa.com("AttributeInstance.value", "antigo");
		AttributeInstance texto = massa.um(AttributeInstance.class);
		StructureLevelInstance nivel = massa.um(StructureLevelInstance.class);
		Attribute numero = massa.novo(Attribute.class);
		numero.setType(NumberField.class.getCanonicalName());
		cenario.salvar(numero);
		StructureLevelInstance agregado = cenario.salvar(massa.novo(StructureLevelInstance.class));
		AggregateIndicator componente = new AggregateIndicator();
		componente.setIndicator(agregado);
		componente.setAggregate(nivel);
		componente.setPercentage(100.0);
		cenario.salvar(componente);

		for (boolean agregar : new boolean[] { false, true }) {
			String json = String.format("{\"levelInstance\":{\"id\":%s,\"name\":\"Nome novo\",\"aggregate\":%s,\"indicatorList\":[],\"level\":"
					+ "{\"id\":%s,\"attributes\":[{\"id\":%s,\"attributeInstance\":{\"value\":\"novo\"}},{\"id\":%s,\"attributeInstance\":{\"value\":\"%s\"}}]}}}",
					nivel.getId(), agregar, nivel.getLevel().getId(), texto.getAttribute().getId(), numero.getId(), agregar ? "1" : "abc");
			Resposta recusa = cenario.enviarJson(StructureController.class, "saveLevelAttributesInstance", json);
			assertEquals(recusa.toString(), 400, recusa.status());
			cenario.novaRequisicao();
			assertEquals("antigo", cenario.dao().exists(texto.getId(), AttributeInstance.class).getValue());
			assertEquals(nivel.getName(), cenario.dao().exists(nivel.getId(), StructureLevelInstance.class).getName());
		}
	}

	@Test
	public void formatoEmBrancoEhNumerico() {
		assertEquals(FormatValue.NUMERIC, FormatValue.forAttributeInstance(null));
		assertEquals(FormatValue.NUMERIC, FormatValue.forAttributeInstance(new AttributeInstance()));
	}

	private void responsavel(User pessoa) {
		Attribute campo = massa.novo(Attribute.class);
		campo.setType(ResponsibleField.class.getCanonicalName());
		AttributeInstance valor = massa.novo(AttributeInstance.class);
		valor.setAttribute(cenario.salvar(campo));
		valor.setValue(pessoa.getId().toString());
		cenario.salvar(valor);
	}

	/** O responsável é avisado. Isso não pode impedir a conclusão se ele não for membro da instituição ou se houver mais de um. */
	@Test
	public void planoDeAcaoPodeSerConcluidoSemQuemAvisar() {
		Company b = cenario.instituicao("B");
		User administradorDoSistema = cenario.membro("sistema@b.edu.br", b, AccessLevels.COLABORATOR);
		administradorDoSistema.setAccessLevel(AccessLevels.SYSTEM_ADMIN.getLevel());
		responsavel(cenario.salvar(administradorDoSistema));
		ActionPlan acao = massa.um(ActionPlan.class);
		this.concluir(acao);
		responsavel(cenario.membro("outra@a.edu.br", a, AccessLevels.COLABORATOR));
		this.concluir(acao);
	}

	private void concluir(ActionPlan acao) {
		Resposta resposta = cenario.executar(FieldsController.class, "updateActionPlan", acao.getId(), "01/02/2026", "02/02/2026", true,
				"Ana", "Ação");
		assertTrue(resposta.toString(), resposta.sucesso());
		cenario.novaRequisicao();
		assertTrue(cenario.dao().exists(acao.getId(), ActionPlan.class).isChecked());
	}
}
