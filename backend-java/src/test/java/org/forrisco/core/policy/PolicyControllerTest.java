package org.forrisco.core.policy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.time.LocalDate;
import java.util.List;

import org.forpdi.core.company.Company;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.forpdi.testes.Resposta;
import org.forrisco.core.plan.PlanRisk;
import org.forrisco.core.plan.PlanRiskController;
import org.forrisco.core.unit.Unit;
import org.forrisco.core.unit.UnitBS;
import org.forrisco.risk.Monitor;
import org.forrisco.risk.MonitorHistory;
import org.forrisco.risk.Risk;
import org.forrisco.risk.RiskBS;
import org.forrisco.risk.RiskHistory;
import org.forrisco.risk.RiskLevel;
import org.hibernate.criterion.Restrictions;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

public class PolicyControllerTest {

	/** Duas linhas e três colunas, com os mesmos nomes nos dois eixos e nos graus de risco. */
	private static final String MATRIZ = "[0,0]Baixo;[0,1]Baixo;[0,2]Baixo;[0,3]Médio;"
			+ "[1,0]Alto;[1,1]Baixo;[1,2]Médio;[1,3]Alto;[2,1]Baixo;[2,2]Médio;[2,3]Alto";

	@Rule
	public Cenario cenario = new Cenario();

	private Massa massa;
	private Policy politica;
	private Risk risco;

	@Before
	public void preparar() {
		Company a = cenario.instituicao("A");
		cenario.em(cenario.dominio(a, "a.edu.br"));
		User admin = cenario.membro("admin@a.edu.br", a, AccessLevels.COMPANY_ADMIN);
		massa = new Massa(cenario, a, admin).com("Policy.nline", 2).com("Policy.ncolumn", 3).com("Policy.matrix", MATRIZ)
				.com("Risk.probability", "Alto").com("Risk.impact", "Alto").com("Monitor.probability", "Baixo")
				.com("Monitor.impact", "Médio").com("RiskLevel.level", "Alto");
		politica = massa.um(Policy.class);
		for (String nome : new String[] { "Baixo", "Médio" }) {
			RiskLevel grau = massa.novo(RiskLevel.class);
			grau.setLevel(nome);
			cenario.salvar(grau);
		}
		risco = massa.um(Risk.class);
		massa.um(Monitor.class);
		cenario.como(admin);
	}

	private Resposta editar(String matriz, String... graus) {
		return editarCom(matriz.contains("Frequente") ? "[Baixo][Frequente]" : "[Baixo][Alto]", matriz, graus);
	}

	private Resposta editarCom(String probabilidades, String matriz, String... graus) {
		Policy nova = new Policy();
		nova.setId(politica.getId());
		nova.setName("Política editada");
		nova.setDescription("descrição");
		nova.setNline(2);
		nova.setNcolumn(3);
		nova.setProbability(probabilidades);
		nova.setImpact("[Baixo][Médio][Alto]");
		nova.setMatrix(matriz);
		nova.setLevels(graus.length);
		nova.setRisk_level(new String[][] { graus, { "0", "1", graus.length > 0 && "abc".equals(graus[0]) ? "x" : "2" } });
		return cenario.executar(PolicyController.class, "Policy", nova);
	}

	private Risk gravado() {
		cenario.novaRequisicao();
		return cenario.dao().exists(risco.getId(), Risk.class);
	}

	@Test
	public void grauVemDaCelulaCertaEmMatrizNaoQuadrada() {
		RiskMatrix matriz = new RiskMatrix(politica);
		assertEquals("Médio", matriz.level("Baixo", "Alto"));
		assertEquals("Baixo", matriz.level("Alto", "Baixo"));
		assertEquals("Alto", matriz.level("Alto", "Alto"));
		assertNull(matriz.level("Outro", "Alto"));
	}

	@Test
	public void renomearProbabilidadeNaoAlteraImpactoDeMesmoNome() {
		Resposta resposta = editar(MATRIZ.replace("[1,0]Alto", "[1,0]Frequente"), "Alto", "Baixo", "Médio");
		assertTrue(resposta.toString(), resposta.sucesso());
		Risk atual = gravado();
		assertEquals("Frequente", atual.getProbability());
		assertEquals("Alto", atual.getImpact());
		assertEquals("Alto", atual.getRiskLevel().getLevel());
		Monitor monitor = cenario.dao().exists(massa.um(Monitor.class).getId(), Monitor.class);
		assertEquals("Baixo", monitor.getProbability());
		assertEquals("Médio", monitor.getImpact());
	}

	/** A tela antiga deixava gravar os nomes com espaços em volta só na matriz. */
	@Test
	public void espacosEmVoltaDosNomesNaoImpedemOCadastroDeRiscos() throws Exception {
		String comEspacos = MATRIZ.replace("[1,0]Alto", "[1,0] Alto" + (char) 0xA0).replace("Médio", "Médio\t");
		Resposta resposta = editar(comEspacos, " Alto", "Baixo", "Médio ");
		assertTrue(resposta.toString(), resposta.sucesso());
		RiskBS bs = cenario.executarBS(RiskBS.class);
		for (String[] caso : new String[][] { { "Alto", "Alto", "Alto" }, { "Baixo", "Alto", "Médio" } }) {
			Risk novo = massa.novo(Risk.class);
			novo.setProbability(caso[0]);
			novo.setImpact(caso[1]);
			assertEquals(caso[2], bs.getRiskLevelByRisk(novo, null).getLevel().trim());
		}
	}

	/** Eles separam os nomes na matriz gravada. */
	@Test
	public void nomesNaoTemColcheteNemPontoEVirgula() {
		for (Resposta resposta : new Resposta[] { editar(MATRIZ, "Alto", "Baixo", "Mé]dio"), editar(MATRIZ, "Alto", "Baixo", "Mé;dio"),
				editarCom("[Baixo][Al]to]", MATRIZ, "Alto", "Baixo", "Médio"), editarCom("[Baixo][Al;to]", MATRIZ, "Alto", "Baixo", "Médio") }) {
			assertEquals(400, resposta.status());
			assertTrue(resposta.toString(), resposta.corpo().contains("não podem ter"));
		}
	}

	private Resposta mudarOPlanoPara(Policy nova) {
		cenario.novaRequisicao();
		PlanRisk pedido = new PlanRisk();
		pedido.setId(massa.um(PlanRisk.class).getId());
		pedido.setName("Plano");
		pedido.setPolicy(nova);
		return cenario.executar(PlanRiskController.class, "editPlanRisk", pedido);
	}

	private Policy outraPolitica(String matriz) {
		Policy nova = massa.novo(Policy.class);
		nova.setMatrix(matriz);
		cenario.salvar(nova);
		for (String nome : new String[] { "Baixo", "Médio", "Alto" }) {
			RiskLevel grau = massa.novo(RiskLevel.class);
			grau.setPolicy(nova);
			grau.setLevel(nome);
			cenario.salvar(grau);
		}
		return nova;
	}

	/** Um plano levado por engano para outra política precisa poder voltar. */
	@Test
	public void trocarAPoliticaDoPlanoLevaOsRiscosParaOsGrausDela() {
		Policy nova = outraPolitica(MATRIZ);
		Resposta resposta = mudarOPlanoPara(nova);
		assertTrue(resposta.toString(), resposta.sucesso());
		assertEquals("Alto", gravado().getRiskLevel().getLevel());
		assertEquals(nova.getId(), gravado().getRiskLevel().getPolicy().getId());
		assertTrue(mudarOPlanoPara(politica).sucesso());
		assertEquals(politica.getId(), gravado().getRiskLevel().getPolicy().getId());
	}

	@Test
	public void aNovaPoliticaPrecisaServirParaOsRiscosDoPlano() {
		Resposta resposta = mudarOPlanoPara(outraPolitica(MATRIZ.replace("[1,0]Alto", "[1,0]Frequente")));
		assertEquals(400, resposta.status());
		assertTrue(resposta.toString(), resposta.corpo().contains("não tem a probabilidade ou o impacto do risco"));
		assertTrue("Diz como resolver", resposta.corpo().contains("Inclua-os nela, ou cadastre o risco de novo depois da troca."));
		cenario.novaRequisicao();
		assertEquals(politica.getId(), cenario.dao().exists(massa.um(PlanRisk.class).getId(), PlanRisk.class).getPolicy().getId());
		assertEquals(politica.getId(), gravado().getRiskLevel().getPolicy().getId());
	}

	/** Senão, os riscos ficariam sem grau: os rótulos deles não estariam na matriz. */
	@Test
	public void matrizPrecisaUsarOsRotulosDaPolitica() {
		for (Resposta resposta : new Resposta[] { editar(MATRIZ, "Crítico", "Baixo", "Médio"),
				editarCom("[Baixo][Frequente]", MATRIZ, "Alto", "Baixo", "Médio"),
				editar(MATRIZ.replace("[2,3]Alto", "[2,3]Grave"), "Alto", "Baixo", "Médio"),
				editar(MATRIZ.replace("[0,3]Médio", "[0,3]"), "Alto", "Baixo", "Médio") }) {
			assertEquals(400, resposta.status());
			assertTrue(resposta.toString(), resposta.corpo().contains("não corresponde aos graus"));
		}
		assertEquals("Alto", gravado().getRiskLevel().getLevel());
		assertEquals(MATRIZ, cenario.dao().exists(politica.getId(), Policy.class).getMatrix());
		assertTrue("Espaços no fim não importam", editar(MATRIZ.replace("[0,0]Baixo", "[0,0]Baixo "), "Alto", "Baixo", "Médio").sucesso());
	}

	@Test
	public void edicaoInvalidaNaoAlteraNada() {
		assertEquals(400, editar("[0,0]Baixo", "Alto", "Baixo", "Médio").status());
		assertEquals("Cor inválida no último grau", 400, editar(MATRIZ, "abc", "def", "ghi").status());
		cenario.novaRequisicao();
		assertEquals("A troca dos primeiros graus foi desfeita", 3, cenario.dao().newCriteria(RiskLevel.class)
				.add(Restrictions.eq("deleted", false)).list().size());
		assertEquals("Alto", gravado().getRiskLevel().getLevel());
	}

	@Test
	public void edicaoSemGrausNaoApagaOsExistentes() {
		Risk atual = gravado();
		atual.setDeleted(true);
		cenario.dao().persist(atual);
		assertEquals(400, editar(MATRIZ).status());
		cenario.novaRequisicao();
		assertEquals(3, cenario.dao().newCriteria(RiskLevel.class).add(Restrictions.eq("deleted", false)).list().size());
	}

	@Test
	public void historicoZeraOGrauSemRiscosEUsaOMesDeCadaGrafico() {
		UnitBS bs = cenario.executarBS(UnitBS.class);
		PlanRisk plano = bs.exists(massa.um(PlanRisk.class).getId(), PlanRisk.class);
		bs.updateHistory(plano, true);
		bs.updateMonitorHistory(plano);
		Risk atual = gravado();
		atual.setDeleted(true);
		cenario.dao().persist(atual);
		bs = cenario.executarBS(UnitBS.class);
		bs.updateHistory(bs.exists(plano.getId(), PlanRisk.class), true);

		cenario.novaRequisicao();
		List<?> historico = cenario.dao().newCriteria(RiskHistory.class)
				.add(Restrictions.eq("unit", massa.um(Unit.class))).list();
		assertEquals(1, historico.size());
		RiskHistory mes = (RiskHistory) historico.get(0);
		assertEquals(0, mes.getQuantity());
		MonitorHistory monitoramento = (MonitorHistory) cenario.dao().newCriteria(MonitorHistory.class).setMaxResults(1)
				.uniqueResult();
		assertEquals("O gráfico de riscos conta de 1 a 12", LocalDate.now().getMonthValue(), mes.getMonth());
		assertEquals("O de monitoramento, de 0 a 11", LocalDate.now().getMonthValue() - 1, monitoramento.getMonth());
	}
}
