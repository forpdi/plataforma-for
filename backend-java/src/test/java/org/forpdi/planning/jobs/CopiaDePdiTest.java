package org.forpdi.planning.jobs;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.stream.Collectors;

import org.forpdi.planning.fields.table.TableValues;
import org.forpdi.planning.fields.table.TableInstance;
import org.forpdi.planning.fields.schedule.ScheduleValues;
import org.forpdi.planning.fields.schedule.ScheduleInstance;
import org.forpdi.core.company.Company;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.planning.attribute.AggregateIndicator;
import org.forpdi.planning.attribute.Attribute;
import org.forpdi.planning.attribute.AttributeInstance;
import org.forpdi.planning.attribute.types.DateField;
import org.forpdi.planning.attribute.types.enums.CalculationType;
import org.forpdi.planning.fields.attachment.Attachment;
import org.forpdi.planning.plan.Plan;
import org.forpdi.planning.plan.PlanBS;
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
import org.hibernate.criterion.Order;
import org.hibernate.criterion.Restrictions;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.mockito.Mockito;

/** A cópia de um PDI não pode depender do original. */
public class CopiaDePdiTest {

	@Rule
	public Cenario cenario = new Cenario();

	private Company a;
	private User administrador;
	private Massa massa;
	private StructureLevel indicador;
	private StructureLevelInstance matriculas;
	private StructureLevelInstance evasao;
	private StructureLevelInstance externo;
	private StructureLevelInstance agregado;

	@Before
	public void preparar() {
		a = cenario.instituicao("A");
		administrador = cenario.membro("admin@a.edu.br", a, AccessLevels.COMPANY_ADMIN);
		cenario.em(cenario.dominio(a, "a.edu.br")).como(administrador);
		massa = new Massa(cenario, a, administrador);
		indicador = massa.novo(StructureLevel.class);
		indicador.setIndicator(true);
		cenario.salvar(indicador);
		Plan primeiro = massa.um(Plan.class);
		primeiro.setPerformance(70.0);
		primeiro.setMinimumAverage(60.0);
		primeiro.setMaximumAverage(80.0);
		cenario.salvar(primeiro);
		PlanMacro outroPdi = cenario.salvar(massa.novo(PlanMacro.class));
		agregado = nivel("Agregado", plano(massa.um(PlanMacro.class)), 50.0); // é copiado antes dos componentes do outro plano
		matriculas = nivel("Matrículas", primeiro, 40.0);
		evasao = nivel("Evasão", primeiro, 60.0);
		externo = nivel("De outro PDI", plano(outroPdi), 20.0);
		agregado.setAggregate(true);
		agregado.setCalculation(CalculationType.WEIGHTED_AVG);
		cenario.salvar(agregado);
		compor(agregado, matriculas, 50.0);
		compor(agregado, evasao, 30.0);
		compor(agregado, externo, 20.0);
	}

	private Plan plano(PlanMacro pdi) {
		Plan plano = massa.novo(Plan.class);
		plano.setParent(pdi);
		return cenario.salvar(plano);
	}

	private StructureLevelInstance nivel(String nome, Plan plano, Double valor) {
		StructureLevelInstance nivel = massa.novo(StructureLevelInstance.class);
		nivel.setName(nome);
		nivel.setLevel(indicador);
		nivel.setPlan(plano);
		nivel.setLevelValue(valor);
		nivel.setLevelMinimum(valor - 10);
		nivel.setLevelMaximum(valor + 10);
		return cenario.salvar(nivel);
	}

	private void compor(StructureLevelInstance agregado, StructureLevelInstance componente, double peso) {
		AggregateIndicator vinculo = new AggregateIndicator();
		vinculo.setIndicator(agregado);
		vinculo.setAggregate(componente);
		vinculo.setPercentage(peso);
		cenario.salvar(vinculo);
	}

	private Long copiar(boolean conteudo) {
		PlanMacro copia = massa.novo(PlanMacro.class);
		copia.setId(massa.um(PlanMacro.class).getId());
		cenario.como(administrador);
		Resposta resposta = cenario.executar(PlanController.class, "duplicate", copia, true, conteudo, false, false);
		assertTrue(resposta.toString(), resposta.sucesso());
		cenario.novaRequisicao();
		return resposta.dados().getAsJsonObject().get("id").getAsLong();
	}

	private StructureLevelInstance copiaDe(StructureLevelInstance original, Long pdi) {
		return (StructureLevelInstance) cenario.dao().newCriteria(StructureLevelInstance.class).createAlias("plan", "plan")
				.add(Restrictions.eq("plan.parent.id", pdi)).add(Restrictions.eq("name", original.getName())).uniqueResult();
	}

	private List<String> composicao(StructureLevelInstance agregado) {
		return cenario.dao().findByCriteria(cenario.dao().newCriteria(AggregateIndicator.class)
				.add(Restrictions.eq("indicator", agregado)).addOrder(Order.asc("id")), AggregateIndicator.class).stream()
				.map(vinculo -> vinculo.getAggregate().getId() + " " + vinculo.getPercentage()).collect(Collectors.toList());
	}

	@Test
	public void agregadoDaCopiaUsaOsIndicadoresDaCopia() {
		for (boolean conteudo : new boolean[] { true, false }) {
			Long pdi = copiar(conteudo);
			assertEquals(java.util.Arrays.asList(copiaDe(matriculas, pdi).getId() + " 50.0", copiaDe(evasao, pdi).getId() + " 30.0",
					externo.getId() + " 20.0"), composicao(copiaDe(agregado, pdi)));
		}
		assertEquals("O original não muda", 3, composicao(agregado).size());
	}

	@Test
	public void mudarOOriginalNaoMudaACopia() {
		Long pdi = copiar(true);
		OnLevelInstanceUpdateTask tarefa = new OnLevelInstanceUpdateTask();
		StructureLevelInstance original = cenario.dao().exists(matriculas.getId(), StructureLevelInstance.class);
		nivelAbaixo(original, 100.0);
		tarefa.add(original);
		StructureLevelInstance copia = copiaDe(evasao, pdi);
		nivelAbaixo(copia, 90.0);
		tarefa.add(copia);
		tarefa.process(cenario.factory());
		cenario.novaRequisicao();
		assertEquals("100 x 50% + 60 x 30% + 20 x 20%", 72, copiaDe(agregado, massa.um(PlanMacro.class).getId()).getLevelValue(), 0.001);
		assertEquals("40 x 50% + 90 x 30% + 20 x 20%", 51, copiaDe(agregado, pdi).getLevelValue(), 0.001);
	}

	private void nivelAbaixo(StructureLevelInstance pai, double valor) {
		StructureLevel meta = massa.novo(StructureLevel.class);
		meta.setGoal(true);
		StructureLevelInstance nivel = massa.novo(StructureLevelInstance.class);
		nivel.setLevel(cenario.salvar(meta));
		nivel.setPlan(pai.getPlan());
		nivel.setParent(pai.getId());
		nivel.setLevelValue(valor);
		nivel.setLevelMinimum(valor);
		nivel.setLevelMaximum(valor);
		cenario.salvar(nivel);
		Attribute fim = massa.novo(Attribute.class);
		fim.setType(DateField.class.getCanonicalName());
		fim.setFinishDate(true);
		fim.setLevel(meta);
		AttributeInstance data = massa.novo(AttributeInstance.class);
		data.setAttribute(cenario.salvar(fim));
		data.setLevelInstance(nivel);
		data.setValueAsDate(java.sql.Date.valueOf("2026-01-31"));
		cenario.salvar(data);
	}

	@Test
	public void aExclusaoDaCopiaLiberaOsIndicadores() {
		Long copia = copiar(true);
		compor(copiaDe(agregado, copia), matriculas, 10.0); // como as versões anteriores faziam
		assertRecusada("Agregado", matriculas);
		cenario.novaRequisicao();
		for (AggregateIndicator vinculo : cenario.dao().findByCriteria(
				cenario.dao().newCriteria(AggregateIndicator.class).add(Restrictions.eq("indicator", agregado)), AggregateIndicator.class)) {
			vinculo.setDeleted(true);
			cenario.salvar(vinculo);
		}
		assertRecusada("Agregado", matriculas);
		cenario.novaRequisicao();
		PlanMacro excluido = cenario.dao().exists(copia, PlanMacro.class);
		excluido.setDeleted(true);
		cenario.salvar(excluido);
		cenario.novaRequisicao();
		Resposta resposta = this.excluir(matriculas);
		assertTrue(resposta.toString(), resposta.sucesso());
	}

	private Resposta excluir(StructureLevelInstance nivel) {
		StructureLevelInstance pedido = new StructureLevelInstance();
		pedido.setId(nivel.getId());
		return cenario.executar(StructureController.class, "deleteLevelAttributesInstance", pedido);
	}

	private void assertRecusada(String motivo, StructureLevelInstance nivel) {
		cenario.novaRequisicao();
		Resposta resposta = this.excluir(nivel);
		assertTrue(resposta.toString(), resposta.status() == 400 && resposta.corpo().contains(motivo));
	}

	@Test
	public void copiaMantemODesempenhoAsMetasConcluidasEOsAnexos() {
		Date conclusao = java.sql.Date.valueOf("2026-03-01");
		matriculas.setClosed(true);
		matriculas.setClosedDate(conclusao);
		cenario.salvar(matriculas);
		for (int i = 0; i < 12; i++) { // mais de uma página
			Attachment anexo = massa.novo(Attachment.class);
			anexo.setLevelInstance(matriculas);
			anexo.setName("anexo" + i + ".pdf");
			anexo.setFileLink("/plataforma-for/api/file/" + (i + 1));
			anexo.setDeleted(i == 0);
			cenario.salvar(anexo);
		}
		Attachment antigo = massa.novo(Attachment.class); // as versões anteriores aceitavam qualquer endereço
		antigo.setLevelInstance(matriculas);
		cenario.salvar(antigo);
		try (Session sessao = cenario.factory().openSession()) {
			sessao.beginTransaction();
			sessao.createQuery("update org.forpdi.planning.fields.attachment.Attachment set fileLink = 'javascript:void(0)' where id = " + antigo.getId()).executeUpdate();
			sessao.getTransaction().commit();
		}
		cenario.novaRequisicao();
		StructureLevelInstance copia = copiaDe(matriculas, copiar(true));
		assertTrue(copia.isClosed());
		assertEquals(conclusao.getTime(), copia.getClosedDate().getTime());
		assertEquals(40, copia.getLevelValue(), 0);
		assertEquals(30, copia.getLevelMinimum(), 0);
		assertEquals(50, copia.getLevelMaximum(), 0);
		assertEquals(70, copia.getPlan().getPerformance(), 0);
		assertEquals(60, copia.getPlan().getMinimumAverage(), 0);
		assertEquals(80, copia.getPlan().getMaximumAverage(), 0);
		List<Attachment> anexos = anexos(copia);
		assertEquals("Só os que não foram excluídos e ainda abrem", 11, anexos.size());
		assertEquals("/plataforma-for/api/file/2", anexos.get(0).getFileLink());
		assertEquals("Os do original continuam nele", 13, anexos(matriculas).size());

		StructureLevelInstance semConteudo = copiaDe(matriculas, copiar(false));
		assertFalse(semConteudo.isClosed());
		assertNull(semConteudo.getClosedDate());
		assertNull(semConteudo.getLevelValue());
		assertNull(semConteudo.getPlan().getPerformance());
		assertEquals(0, anexos(semConteudo).size());
	}

	private List<Attachment> anexos(StructureLevelInstance nivel) {
		return cenario.dao().findByCriteria(cenario.dao().newCriteria(Attachment.class).add(Restrictions.eq("levelInstance", nivel))
				.addOrder(Order.asc("id")), Attachment.class);
	}

	/** Antes, o que não era copiado só aparecia no log, e a cópia ficava incompleta. */
	@Test
	public void copiaIncompletaEhRecusada() {
		StructureBS niveis = Mockito.spy(cenario.executarBS(StructureBS.class));
		PlanMacro copia = cenario.salvar(massa.novo(PlanMacro.class));
		PlanBS planos = cenario.executarBS(PlanBS.class);
		assertTrue(planos.duplicatePlanLevel(massa.um(PlanMacro.class), copia, niveis, true, new HashMap<>()));
		Mockito.doReturn(false).when(niveis).duplicateAttributeInstance(Mockito.any(), Mockito.any());
		assertFalse(planos.duplicatePlanLevel(massa.um(PlanMacro.class), copia, niveis, true, new HashMap<>()));
	}

	/** Um agregado composto por um plano arquivado continuava ligado ao original. */
	@Test
	public void oPlanoArquivadoTambemEhCopiadoEContinuaArquivado() {
		Plan arquivado = cenario.dao().exists(matriculas.getPlan().getId(), Plan.class);
		arquivado.setArchived(true);
		cenario.salvar(arquivado);
		cenario.novaRequisicao();
		Long pdi = copiar(true);
		assertTrue(copiaDe(matriculas, pdi).getPlan().isArchived());
		assertEquals(copiaDe(matriculas, pdi).getId() + " 50.0", composicao(copiaDe(agregado, pdi)).get(0));
	}

	@Test
	public void asLinhasDoNivelVaoComACopia() {
		ScheduleValues valor = massa.um(ScheduleValues.class);
		valor.getScheduleInstance().setLevelInstanceId(matriculas.getId());
		cenario.salvar(valor.getScheduleInstance());
		TableValues daTabela = massa.um(TableValues.class);
		daTabela.getTableInstance().setLevelInstanceId(evasao.getId());
		cenario.salvar(daTabela.getTableInstance());
		cenario.novaRequisicao();
		Long pdi = copiar(true);
		ScheduleInstance linha = (ScheduleInstance) cenario.dao().newCriteria(ScheduleInstance.class)
				.add(Restrictions.eq("levelInstanceId", copiaDe(matriculas, pdi).getId())).uniqueResult();
		assertEquals(valor.getScheduleInstance().getDescription(), linha.getDescription());
		assertEquals(valor.getValue(), linha.getScheduleValues().get(0).getValue());
		TableInstance copiada = (TableInstance) cenario.dao().newCriteria(TableInstance.class)
				.add(Restrictions.eq("levelInstanceId", copiaDe(evasao, pdi).getId())).uniqueResult();
		assertEquals(daTabela.getValue(), copiada.getTableValues().get(0).getValue());
	}
}
