package org.forpdi.planning.jobs;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Date;

import org.forpdi.core.company.Company;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.core.utils.BrazilianDate;
import org.forpdi.planning.attribute.Attribute;
import org.forpdi.planning.attribute.AttributeInstance;
import org.forpdi.planning.attribute.types.TextField;
import org.forpdi.planning.attribute.types.enums.Periodicity;
import org.forpdi.planning.structure.StructureController;
import org.forpdi.planning.structure.StructureLevel;
import org.forpdi.planning.structure.StructureLevelInstance;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.forpdi.testes.Resposta;
import org.hibernate.criterion.Restrictions;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.mockito.Mockito;

import br.com.caelum.vraptor.boilerplate.HibernateDAO;

public class GeracaoDeMetasTest {

	@Rule
	public Cenario cenario = new Cenario();

	private Massa massa;
	private StructureLevelInstance indicador;

	@Before
	public void preparar() {
		Company a = cenario.instituicao("A");
		cenario.em(cenario.dominio(a, "a.edu.br"));
		User gerente = cenario.membro("gerente@a.edu.br", a, AccessLevels.MANAGER);
		massa = new Massa(cenario, a, gerente).com("StructureLevel.sequence", 0);
		indicador = massa.um(StructureLevelInstance.class);
		cenario.como(gerente);
	}

	private void atributo(String marca, String valor) {
		Attribute atributo = massa.novo(Attribute.class);
		atributo.setPeriodicityField("periodicidade".equals(marca));
		atributo.setBeginField("início".equals(marca));
		atributo.setEndField("fim".equals(marca));
		cenario.salvar(atributo);
		AttributeInstance instancia = massa.novo(AttributeInstance.class);
		instancia.setAttribute(atributo);
		instancia.setValue(valor);
		cenario.salvar(instancia);
	}

	private Resposta gerar(String periodicidade, String inicio, String fim) {
		atributo("periodicidade", periodicidade);
		atributo("início", inicio);
		atributo("fim", fim);
		cenario.novaRequisicao();
		return cenario.executar(StructureController.class, "goalsGenerate", indicador.getId(), "Meta", null, "", 1.0, 1.0, 1.0);
	}

	private void assertRecusada(Resposta resposta, String motivo) {
		assertEquals(resposta.toString(), 400, resposta.status());
		assertTrue(resposta.toString(), resposta.corpo().contains(motivo));
	}

	@Test
	public void recusaPeriodicidadeDesconhecida() {
		assertRecusada(gerar("Diaria", "01/01/2026", "02/01/2026"), "periodicidade do indicador não é reconhecida");
	}

	@Test
	public void recusaPeriodoComMetasDemais() {
		assertRecusada(gerar("Diária", "01/01/2026", "01/01/2126"), "mais de 3660 metas");
	}

	@Test
	public void geraAsMetasDeUmPeriodoComum() {
		StructureLevel meta = massa.novo(StructureLevel.class);
		meta.setSequence(1);
		meta.setGoal(true);
		cenario.salvar(meta);
		for (int i = 0; i < 2; i++) {
			Attribute atributo = massa.novo(Attribute.class);
			atributo.setLevel(meta);
			cenario.salvar(atributo);
		}
		Resposta resposta = gerar("Diária", "01/01/2026", "05/01/2036");
		assertTrue(resposta.toString(), resposta.sucesso());
	}

	private int geradas(String periodicidade, String inicio, String fim) {
		Attribute atributo = new Attribute();
		atributo.setType(TextField.class.getCanonicalName());
		StructureLevel nivel = new StructureLevel();
		nivel.setAttributes(Arrays.asList(atributo, atributo));
		HibernateDAO dao = Mockito.mock(HibernateDAO.class);
		new GoalsGenerationTask().generate(new GoalDTO(1L, null, nivel, "Meta", null, "", 1, 1, 1, periodicidade,
				BrazilianDate.parse(inicio), BrazilianDate.parse(fim)), dao);
		return (int) Mockito.mockingDetails(dao).getInvocations().stream()
				.filter(chamada -> chamada.getArguments().length > 0 && chamada.getArgument(0) instanceof StructureLevelInstance).count();
	}

	@Test(timeout = 20000)
	public void aTarefaSempreTermina() {
		assertEquals("Pedido que já estava na fila", 0, geradas("Qualquer", "01/01/2026", "02/01/2026"));
		assertEquals(0, geradas(null, "01/01/2026", "02/01/2026"));
		assertEquals(0, geradas("Mensal", "02/01/2026", "01/01/2026"));
		int[] esperadas = { 731, 105, 49, 24, 12, 8, 4, 2, 1 };
		for (Periodicity periodicidade : Periodicity.values()) {
			assertEquals(periodicidade.getName(), esperadas[periodicidade.ordinal()],
					geradas(periodicidade.getName(), "01/01/2027", "01/01/2029"));
		}
	}

	@Test
	public void limiteContaOsPeriodosDoIntervalo() {
		Date inicio = BrazilianDate.parse("01/01/2026");
		assertFalse(Periodicity.DAILY.exceeds(3, inicio, BrazilianDate.parse("04/01/2026")));
		assertTrue(Periodicity.DAILY.exceeds(3, inicio, BrazilianDate.parse("05/01/2026")));
		assertFalse(Periodicity.DAILY.exceeds(3, inicio, BrazilianDate.parse("01/01/2025")));
		assertNull(Periodicity.byName("mensal"));
		assertEquals(0, cenario.dao().newCriteria(StructureLevelInstance.class).add(Restrictions.eq("name", "Meta")).list().size());
	}
}
