package org.forrisco.core.unit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.forpdi.core.company.Company;
import org.forpdi.core.jobs.EmailSenderTask;
import org.forpdi.core.jobs.NotificationEmail;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.system.Archive;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.forpdi.testes.Resposta;
import org.forrisco.core.plan.PlanRisk;
import org.forrisco.core.plan.PlanRiskController;
import org.forrisco.core.process.Process;
import org.forrisco.core.process.ProcessController;
import org.forrisco.core.process.ProcessUnit;
import org.forrisco.risk.Incident;
import org.forrisco.risk.Risk;
import org.forrisco.risk.RiskLevel;
import org.forrisco.risk.objective.RiskActivity;
import org.hibernate.criterion.Restrictions;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

public class UnitControllerTest {

	@Rule
	public Cenario cenario = new Cenario();

	private Massa massa;
	private User chefe;
	private PlanRisk plano;

	@Before
	public void preparar() {
		Company a = cenario.instituicao("A");
		cenario.em(cenario.dominio(a, "a.edu.br"));
		chefe = cenario.membro("chefe@a.edu.br", a, AccessLevels.COMPANY_ADMIN);
		massa = new Massa(cenario, a, chefe).com("Process.file", null).com("Process.fileLink", "");
		plano = massa.um(PlanRisk.class);
	}

	private Unit unidade(String nome) {
		Unit unit = massa.novo(Unit.class);
		unit.setName(nome);
		return cenario.salvar(unit);
	}

	private Risk risco(Unit unit, String nome) {
		Risk risco = massa.novo(Risk.class);
		risco.setUnit(unit);
		risco.setName(nome);
		cenario.salvar(risco);
		Incident incidente = massa.novo(Incident.class);
		incidente.setRisk(risco);
		incidente.setDescription("incidente de " + nome);
		cenario.salvar(incidente);
		return risco;
	}

	private Process processo(Unit criadora, Unit... vinculadas) {
		Process processo = massa.novo(Process.class);
		processo.setUnitCreator(criadora);
		cenario.salvar(processo);
		for (Unit unit : vinculadas) {
			ProcessUnit vinculo = new ProcessUnit();
			vinculo.setProcess(processo);
			vinculo.setUnit(unit);
			vinculo.setDeleted(false);
			cenario.salvar(vinculo);
		}
		return processo;
	}

	private Process ler(Process processo) {
		cenario.novaRequisicao();
		return cenario.dao().exists(processo.getId(), Process.class);
	}

	@SuppressWarnings("unchecked")
	private List<ProcessUnit> vinculos(Process processo) {
		cenario.novaRequisicao();
		return cenario.dao().newCriteria(ProcessUnit.class).add(Restrictions.eq("process", processo))
				.add(Restrictions.eq("deleted", false)).list();
	}

	@Test
	public void unidadeComRiscosNaoEhExcluida() {
		Unit unidade = unidade("com risco");
		massa.um(RiskLevel.class);
		risco(unidade, "risco");
		cenario.como(chefe);
		Resposta resposta = cenario.executar(UnitController.class, "deleteUnit", unidade.getId());
		assertEquals(400, resposta.status());
		assertTrue(resposta.toString(), resposta.corpo().contains("possui riscos ou subunidades"));
		cenario.novaRequisicao();
		assertFalse(cenario.dao().exists(unidade.getId(), Unit.class).isDeleted());
	}

	/** A lista de unidades da tela pode ter sido carregada antes da exclusão. */
	@Test
	public void processoNaoFicaLigadoAUnidadeExcluida() {
		Unit criadora = unidade("criadora");
		Unit excluida = unidade("excluida");
		excluida.setDeleted(true);
		cenario.salvar(excluida);
		Process processo = processo(criadora, criadora, excluida);
		processo.setUnit(criadora);
		processo.setRelatedUnits(Arrays.asList(criadora, excluida));
		cenario.como(chefe);
		assertTrue(cenario.executar(ProcessController.class, "updateProcess", processo).sucesso());
		assertEquals(1, vinculos(processo).size());
		assertEquals(criadora.getId(), vinculos(processo).get(0).getUnit().getId());
	}

	@Test
	public void excluirUnidadeSoExcluiOsProcessosCriadosPorEla() {
		Unit criadora = unidade("criadora");
		Unit relacionada = unidade("relacionada");
		Process processo = processo(criadora, criadora, relacionada);
		cenario.como(chefe);

		assertTrue(cenario.executar(UnitController.class, "deleteUnit", relacionada.getId()).sucesso());
		assertFalse(ler(processo).isDeleted());
		assertEquals(1, vinculos(processo).size());

		assertTrue(cenario.executar(UnitController.class, "deleteUnit", criadora.getId()).sucesso());
		assertTrue(ler(processo).isDeleted());
		assertTrue(vinculos(processo).isEmpty());
	}

	/** A cópia de uma unidade em outro plano usa os mesmos processos, que sumiam dela com a exclusão da original. */
	@Test
	public void processoUsadoPorOutraUnidadePassaParaEla() {
		Unit excluida = unidade("excluida");
		Unit criadora = unidade("criadora");
		Unit copia = unidade("copia");
		Process processo = processo(criadora, excluida, criadora, copia);
		excluida.setDeleted(true); // o vínculo ficou de uma versão anterior
		cenario.salvar(excluida);
		cenario.como(chefe);
		assertTrue(cenario.executar(UnitController.class, "deleteUnit", criadora.getId()).sucesso());
		assertFalse(ler(processo).isDeleted());
		assertEquals("Quem pode editar", copia.getId(), ler(processo).getUnitCreator().getId());
		assertTrue(cenario.executar(UnitController.class, "deleteUnit", copia.getId()).sucesso());
		assertTrue(ler(processo).isDeleted());
		assertTrue(vinculos(processo).isEmpty());
	}

	private void usar(Risk risco, Process processo) {
		RiskActivity atividade = new RiskActivity(); // a Massa criaria outro risco neste plano
		atividade.setName("Atividade");
		atividade.setLinkFPDI("");
		atividade.setRisk(risco);
		atividade.setProcess(processo);
		cenario.salvar(atividade);
	}

	@Test
	public void processoComRiscoSoImpedeAExclusaoSeNaoHouverOutraUnidade() {
		massa.um(RiskLevel.class);
		Unit criadora = unidade("criadora");
		Unit vizinha = unidade("vizinha");
		PlanRisk outroPlano = massa.novo(PlanRisk.class);
		outroPlano.setName("Plano B");
		Unit copia = massa.novo(Unit.class);
		copia.setPlanRisk(cenario.salvar(outroPlano));
		copia.setName("cópia");
		Process processo = processo(criadora, criadora, vizinha);
		cenario.salvar(copia);
		Risk risco = massa.novo(Risk.class);
		risco.setUnit(copia);
		risco.setName("Evasão");
		usar(cenario.salvar(risco), processo);
		cenario.como(chefe);
		Resposta recusa = cenario.executar(PlanRiskController.class, "deletePlanRisk", plano.getId());
		assertEquals(400, recusa.status());
		for (String onde : new String[] { processo.getName(), "Evasão", "cópia", "Plano B" }) {
			assertTrue(onde + " em " + recusa, recusa.corpo().contains(onde));
		}
		assertFalse("Tudo é desfeito", ler(processo).isDeleted());
		assertEquals(2, vinculos(processo).size());

		ProcessUnit daCopia = new ProcessUnit();
		daCopia.setProcess(processo);
		daCopia.setUnit(copia);
		cenario.salvar(daCopia);
		Resposta aceita = cenario.executar(PlanRiskController.class, "deletePlanRisk", plano.getId());
		assertTrue(aceita.toString(), aceita.sucesso());
		assertFalse(ler(processo).isDeleted());
		assertEquals(copia.getId(), ler(processo).getUnitCreator().getId());
	}

	/** Um anexo antigo sem instituição não abre, mas o processo precisa continuar editável. */
	@Test
	public void processoComAnexoSemInstituicaoPodeSerEditado() {
		Archive semDono = new Archive();
		semDono.setName("antigo.pdf");
		cenario.salvar(semDono);
		Unit criadora = unidade("criadora");
		Process processo = processo(criadora, criadora);
		processo.setFile(semDono);
		cenario.salvar(processo);
		processo.setName("Nome novo");
		processo.setUnit(criadora);
		processo.setRelatedUnits(Arrays.asList(criadora));
		cenario.como(chefe);
		Resposta resposta = cenario.executar(ProcessController.class, "updateProcess", processo);
		assertTrue(resposta.toString(), resposta.sucesso());
		assertEquals("Nome novo", ler(processo).getName());
		assertEquals(semDono.getId(), ler(processo).getFile().getId());

		Archive outro = new Archive();
		outro.setName("outro.pdf");
		processo.setFile(cenario.salvar(outro));
		assertEquals("Só o que já era dele", 400, cenario.executar(ProcessController.class, "updateProcess", processo).status());
	}

	@Test
	public void processoFicaNoMesmoPlanoSeOutraUnidadeDeleOUsa() {
		PlanRisk outroPlano = cenario.salvar(massa.novo(PlanRisk.class));
		Unit emOutroPlano = massa.novo(Unit.class);
		emOutroPlano.setPlanRisk(outroPlano);
		cenario.salvar(emOutroPlano);
		Unit criadora = unidade("criadora");
		Unit vizinha = unidade("vizinha");
		Process processo = processo(criadora, criadora, emOutroPlano, vizinha);
		assertTrue(cenario.como(chefe).executar(UnitController.class, "deleteUnit", criadora.getId()).sucesso());
		assertEquals(vizinha.getId(), ler(processo).getUnitCreator().getId());
	}

	@Test
	@SuppressWarnings("unchecked")
	public void duplicarUnidadeCopiaCadaIncidenteParaOSeuRisco() {
		Unit origem = unidade("origem");
		Unit outra = unidade("outra");
		risco(origem, "risco 1");
		risco(origem, "risco 2");
		Process processo = processo(origem, origem);

		Resposta resposta = cenario.como(chefe).executar(UnitController.class, "duplicateUnit",
				Arrays.asList(origem, outra), plano);
		assertTrue(resposta.toString(), resposta.sucesso());

		cenario.novaRequisicao();
		List<Incident> incidentes = cenario.dao().newCriteria(Incident.class).list();
		assertEquals(4, incidentes.size());
		for (Incident incidente : incidentes) {
			assertEquals("incidente de " + incidente.getRisk().getName(), incidente.getDescription());
		}
		List<ProcessUnit> vinculos = vinculos(processo);
		assertEquals(2, vinculos.size());
		for (ProcessUnit vinculo : vinculos) {
			assertEquals("origem", vinculo.getUnit().getName());
		}
	}

	@Test
	public void duplicaUnidadeDeQuemJaSaiuDaInstituicao() {
		User saiu = cenario.usuario("saiu@a.edu.br", AccessLevels.NONE);
		Unit origem = unidade("origem");
		origem.setUser(saiu);
		cenario.dao().persist(origem);
		Risk risco = risco(origem, "risco");
		risco.setUser(saiu);
		cenario.dao().persist(risco);

		Resposta resposta = cenario.como(chefe).executar(UnitController.class, "duplicateUnit", Arrays.asList(origem),
				plano);
		assertTrue(resposta.toString(), resposta.sucesso());
		cenario.novaRequisicao();
		assertEquals(2, cenario.dao().newCriteria(Risk.class).add(Restrictions.eq("user", saiu)).list().size());

		Unit nova = massa.novo(Unit.class);
		nova.setUser(cenario.usuario("de-fora@b.edu.br", AccessLevels.NONE));
		assertFalse("Quem nunca participou não é aceito",
				cenario.como(chefe).executar(UnitController.class, "save", nova).sucesso());
	}

	@Test
	public void duplicarParaPlanoInexistenteNaoCriaNada() {
		Unit origem = unidade("origem");
		PlanRisk inexistente = new PlanRisk();
		inexistente.setId(999L);
		Resposta resposta = cenario.como(chefe).executar(UnitController.class, "duplicateUnit", Arrays.asList(origem),
				inexistente);
		assertEquals(400, resposta.status());
		cenario.novaRequisicao();
		assertEquals(1, cenario.dao().newCriteria(Unit.class).list().size());
	}

	@Test
	public void avisoDeUnidadeRelacionadaVaiParaOResponsavelGravado() throws Exception {
		assertAvisoVaiParaOResponsavelGravado("updateProcess");
	}

	@Test
	public void processoPodeNaoTerAnexo() {
		Unit unidade = unidade("unidade");
		Process pedido = new Process();
		pedido.setName("Processo");
		pedido.setObjective("Objetivo");
		pedido.setUnit(unidade);
		Resposta resposta = cenario.como(chefe).executar(ProcessController.class, "saveProcess", pedido);
		assertTrue(resposta.toString(), resposta.sucesso());

		pedido = new Process();
		pedido.setId(resposta.dados().getAsJsonObject().get("id").getAsLong());
		pedido.setName("Outro nome");
		pedido.setObjective("Objetivo");
		pedido.setUnit(unidade);
		pedido.setRelatedUnits(new ArrayList<>());
		resposta = cenario.executar(ProcessController.class, "updateProcess", pedido);
		assertTrue(resposta.toString(), resposta.sucesso());
		assertEquals("Outro nome", ler(pedido).getName());

		pedido.setId(null);
		pedido.setFileLink("https://a.edu.br/arquivo.pdf");
		assertFalse("Link sem anexo", cenario.executar(ProcessController.class, "saveProcess", pedido).sucesso());
	}

	@Test
	public void avisoDeProcessoNovoVaiParaOResponsavelGravado() throws Exception {
		assertAvisoVaiParaOResponsavelGravado("saveProcess");
	}

	private void assertAvisoVaiParaOResponsavelGravado(String rota) throws Exception {
		EmailSenderTask fila = cenario.fixar(EmailSenderTask.class, Mockito.mock(EmailSenderTask.class));
		Unit origem = unidade("origem");
		Unit nova = unidade("nova");
		Process processo = processo(origem, origem);

		User forjado = new User();
		forjado.setId(chefe.getId());
		forjado.setName("Outra pessoa");
		forjado.setEmail("fora@exemplo.invalid");
		Unit recebida = new Unit();
		recebida.setId(nova.getId());
		recebida.setUser(forjado);
		Process pedido = new Process();
		pedido.setId("updateProcess".equals(rota) ? processo.getId() : null);
		pedido.setName("Processo");
		pedido.setObjective("Objetivo");
		pedido.setFileLink("");
		pedido.setUnit(origem);
		pedido.setRelatedUnits(new ArrayList<>(Arrays.asList(recebida)));
		if (pedido.getId() == null) {
			cenario.parametroDeContexto("ARQUIVO_UPLOAD_FORPDI", System.getProperty("java.io.tmpdir"));
			Archive arquivo = new Archive();
			arquivo.setName("ausente.pdf");
			arquivo.setCompany(massa.um(Company.class));
			pedido.setFile(cenario.salvar(arquivo));
			pedido.setFileLink("/plataforma-for/api/file/" + arquivo.getId());
		}

		Resposta resposta = cenario.como(chefe).executar(ProcessController.class, rota, pedido);
		assertTrue(resposta.toString(), resposta.sucesso());
		ArgumentCaptor<NotificationEmail> email = ArgumentCaptor.forClass(NotificationEmail.class);
		Mockito.verify(fila).add(email.capture());
		assertEquals("chefe@a.edu.br", email.getValue().getEmail());
		assertFalse(email.getValue().getBody().contains("Outra pessoa"));
	}
}
