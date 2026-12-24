package org.forpdi.planning.structure;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.forpdi.core.company.Company;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.dashboard.DashboardController;
import org.forpdi.planning.plan.PlanController;
import org.forpdi.planning.plan.PlanMacro;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.forpdi.testes.Resposta;
import org.hibernate.criterion.Restrictions;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

/** Nas versões anteriores, excluir um indicador deixava as metas dele soltas. */
public class NiveisSoltosTest {

	@Rule
	public Cenario cenario = new Cenario();

	private Massa massa;
	private StructureLevelInstance indicador;
	private StructureLevelInstance filha;

	@Before
	public void preparar() {
		Company a = cenario.instituicao("A");
		cenario.em(cenario.dominio(a, "a.edu.br"));
		User gerente = cenario.membro("admin@a.edu.br", a, AccessLevels.COMPANY_ADMIN);
		massa = new Massa(cenario, a, gerente);
		massa.um(StructureLevel.class).setSequence(1);
		cenario.salvar(massa.um(StructureLevel.class));
		StructureLevel meta = massa.novo(StructureLevel.class);
		meta.setGoal(true);
		meta.setSequence(2);
		cenario.salvar(meta);
		filha = nivel("filha", meta, null); // gravada antes do indicador
		indicador = nivel("indicador", massa.um(StructureLevel.class), null);
		filha.setParent(indicador.getId());
		cenario.salvar(filha);
		StructureLevelInstance excluido = nivel("excluído", massa.um(StructureLevel.class), null);
		excluido.setDeleted(true);
		cenario.salvar(excluido);
		nivel("solta", meta, excluido.getId());
		cenario.como(gerente);
	}

	private StructureLevelInstance nivel(String nome, StructureLevel tipo, Long pai) {
		StructureLevelInstance nivel = massa.novo(StructureLevelInstance.class);
		nivel.setName(nome);
		nivel.setLevel(tipo);
		nivel.setParent(pai);
		return cenario.salvar(nivel);
	}

	private Resposta excluir(StructureLevelInstance nivel) {
		StructureLevelInstance pedido = new StructureLevelInstance();
		pedido.setId(nivel.getId());
		return cenario.executar(StructureController.class, "deleteLevelAttributesInstance", pedido);
	}

	@Test
	public void nivelComOutrosAbaixoNaoEhExcluido() {
		Resposta resposta = excluir(indicador);
		assertEquals(400, resposta.status());
		assertTrue(resposta.toString(), resposta.corpo().contains("há outros níveis abaixo dele"));
		cenario.novaRequisicao();
		assertFalse(cenario.dao().exists(indicador.getId(), StructureLevelInstance.class).isDeleted());
		assertTrue(excluir(filha).sucesso());
		assertTrue(excluir(indicador).sucesso());
	}

	@Test
	public void copiaDoPdiNaoLevaMetasSoltas() {
		PlanMacro copia = massa.novo(PlanMacro.class);
		copia.setId(massa.um(PlanMacro.class).getId());
		Resposta resposta = cenario.executar(PlanController.class, "duplicate", copia, true, true, false, false);
		assertTrue(resposta.toString(), resposta.sucesso());
		cenario.novaRequisicao();
		List<StructureLevelInstance> copiados = cenario.dao().findByCriteria(cenario.dao().newCriteria(StructureLevelInstance.class)
				.createAlias("plan", "plan").add(Restrictions.ne("plan.parent", massa.um(PlanMacro.class))), StructureLevelInstance.class);
		assertEquals(new TreeSet<>(Arrays.asList("filha", "indicador")),
				copiados.stream().map(StructureLevelInstance::getName).collect(Collectors.toCollection(TreeSet::new)));
		StructureLevelInstance pai = copiados.stream().filter(nivel -> nivel.getName().equals("indicador")).findFirst().get();
		assertEquals(pai.getId(), copiados.stream().filter(nivel -> nivel.getName().equals("filha")).findFirst().get().getParent());
	}

	/** As cópias feitas por versões anteriores têm metas sem o nível de cima. */
	@Test
	public void painelMostraAsDemaisMetas() {
		nivel("sem pai", filha.getLevel(), null);
		Resposta resposta = cenario.executar(DashboardController.class, "communityInfoTable", massa.um(PlanMacro.class).getId(), null,
				null, 1, 50);
		assertTrue(resposta.toString(), resposta.sucesso());
		assertTrue(resposta.toString(), resposta.corpo().contains("filha"));
		assertFalse(resposta.toString(), resposta.corpo().contains("sem pai"));
	}
}
