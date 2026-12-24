package org.forpdi.planning.structure;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.forpdi.core.company.Company;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.planning.attribute.AggregateIndicator;
import org.forpdi.planning.attribute.types.enums.CalculationType;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.forpdi.testes.Resposta;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

public class IndicadorAgregadoTest {

	@Rule
	public Cenario cenario = new Cenario();

	private Massa massa;
	private StructureLevelInstance editado;

	@Before
	public void preparar() {
		Company a = cenario.instituicao("A");
		cenario.em(cenario.dominio(a, "a.edu.br"));
		User gerente = cenario.membro("gerente@a.edu.br", a, AccessLevels.MANAGER);
		massa = new Massa(cenario, a, gerente);
		editado = nivel(true);
		cenario.como(gerente);
	}

	private StructureLevelInstance nivel(boolean indicador) {
		StructureLevel tipo = massa.novo(StructureLevel.class);
		tipo.setIndicator(indicador);
		StructureLevelInstance nivel = massa.novo(StructureLevelInstance.class);
		nivel.setLevel(cenario.salvar(tipo));
		return cenario.salvar(nivel);
	}

	private static StructureLevelInstance referencia(StructureLevelInstance nivel) {
		StructureLevelInstance referencia = new StructureLevelInstance();
		referencia.setId(nivel.getId());
		return referencia;
	}

	private Resposta salvar(StructureLevelInstance declarado, StructureLevelInstance componente) {
		return salvar(declarado, componente, false);
	}

	private Resposta salvar(StructureLevelInstance declarado, StructureLevelInstance componente, boolean retirado) {
		return salvar(declarado, componente, retirado, true);
	}

	private Resposta salvar(StructureLevelInstance declarado, StructureLevelInstance componente, boolean retirado, boolean agregado) {
		AggregateIndicator vinculo = new AggregateIndicator();
		vinculo.setIndicator(referencia(declarado));
		vinculo.setAggregate(componente == null ? null : referencia(componente));
		vinculo.setPercentage(100.0);
		vinculo.setDeleted(retirado);
		StructureLevelInstance pedido = referencia(editado);
		pedido.setName("Nome novo");
		pedido.setAggregate(agregado);
		pedido.setCalculation(CalculationType.NORMAL_AVG);
		pedido.setIndicatorList(new ArrayList<>(Collections.singletonList(vinculo)));
		StructureLevel tipo = new StructureLevel();
		tipo.setAttributes(new ArrayList<>());
		pedido.setLevel(tipo);
		return cenario.executar(StructureController.class, "saveLevelAttributesInstance", pedido);
	}

	private List<AggregateIndicator> vinculos() {
		cenario.novaRequisicao();
		return cenario.dao().findByCriteria(cenario.dao().newCriteria(AggregateIndicator.class), AggregateIndicator.class);
	}

	@Test
	public void soAceitaOutrosIndicadoresESemGravarNadaAntes() {
		for (StructureLevelInstance componente : new StructureLevelInstance[] { editado, nivel(false), null }) {
			Resposta resposta = salvar(editado, componente);
			assertEquals(resposta.toString(), 400, resposta.status());
			assertTrue(resposta.toString(), resposta.corpo().contains("só pode ser composto por outros indicadores"));
			assertEquals(0, vinculos().size());
			assertEquals(editado.getName(), cenario.dao().exists(editado.getId(), StructureLevelInstance.class).getName());
		}
	}

	@Test
	public void oVinculoEhSempreDoIndicadorEditado() {
		StructureLevelInstance componente = nivel(true);
		Resposta resposta = salvar(componente, componente);
		assertTrue(resposta.toString(), resposta.sucesso());
		assertEquals(1, vinculos().size());
		assertEquals(editado.getId(), vinculos().get(0).getIndicator().getId());
		assertEquals(componente.getId(), vinculos().get(0).getAggregate().getId());
		assertTrue("Salvar de novo atualiza o mesmo vínculo", salvar(editado, componente).sucesso());
		assertEquals(1, vinculos().size());
	}

	/** Um vínculo inválido de uma versão anterior precisa poder ser retirado. */
	@Test
	public void oVinculoRetiradoNaoEhConferido() {
		Resposta resposta = salvar(editado, editado, true);
		assertTrue(resposta.toString(), resposta.sucesso());
	}

	@Test
	public void desmarcarAAgregacaoLiberaOsComponentes() {
		StructureLevelInstance componente = nivel(true);
		assertTrue(salvar(editado, componente).sucesso());
		assertTrue(salvar(editado, componente, false, false).sucesso());
		assertTrue(vinculos().get(0).isDeleted());
		assertTrue("Pode voltar a ser agregado", salvar(editado, componente).sucesso());
		assertEquals(1, vinculos().size());
		assertFalse(vinculos().get(0).isDeleted());
	}

	/** A tela envia o número do tipo de cálculo e compara o que recebe com ele. */
	@Test
	public void tipoDeCalculoViajaComoNumero() {
		StructureLevelInstance componente = nivel(true);
		for (CalculationType tipo : CalculationType.values()) {
			String json = "{\"levelInstance\":{\"id\":" + editado.getId() + ",\"name\":\"Nome\",\"aggregate\":true,\"calculation\":\""
					+ tipo.getValue() + "\",\"indicatorList\":[{\"aggregate\":{\"id\":" + componente.getId()
					+ "},\"percentage\":50}],\"level\":{\"attributes\":[]}}}";
			Resposta resposta = cenario.enviarJson(StructureController.class, "saveLevelAttributesInstance", json);
			assertTrue(resposta.toString(), resposta.sucesso());
			assertEquals(tipo.getValue().intValue(), resposta.dados().getAsJsonObject().get("calculation").getAsInt());
			cenario.novaRequisicao();
			assertEquals(tipo, cenario.dao().exists(editado.getId(), StructureLevelInstance.class).getCalculation());
		}
	}
}
