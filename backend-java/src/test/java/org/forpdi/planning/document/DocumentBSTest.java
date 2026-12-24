package org.forpdi.planning.document;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import org.forpdi.planning.attribute.types.StrategicObjective;
import org.forpdi.planning.plan.Plan;
import org.forpdi.planning.structure.StructureLevelInstance;
import org.forpdi.testes.Resposta;
import java.util.List;

import org.forpdi.core.company.Company;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.planning.plan.PlanMacro;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.hibernate.criterion.Order;
import org.junit.Rule;
import org.junit.Test;

public class DocumentBSTest {

	@Rule
	public Cenario cenario = new Cenario();

	/** As seções pré-textuais têm outro leiaute no PDF. */
	@Test
	public void copiaDoDocumentoMantemAsSecoesPreTextuais() {
		Company a = cenario.instituicao("A");
		User gerente = cenario.membro("gerente@a.edu.br", a, AccessLevels.MANAGER);
		Massa massa = new Massa(cenario, a, gerente).com("DocumentSection.preTextSection", true);
		massa.um(DocumentSection.class);
		PlanMacro copia = cenario.salvar(massa.novo(PlanMacro.class));
		cenario.em(cenario.dominio(a, "a.edu.br")).como(gerente);
		assertTrue(cenario.executarBS(DocumentBS.class).duplicateDocument(massa.um(PlanMacro.class), copia, true));
		cenario.novaRequisicao();
		List<DocumentSection> secoes = cenario.dao().findByCriteria(
				cenario.dao().newCriteria(DocumentSection.class).addOrder(Order.asc("id")), DocumentSection.class);
		assertEquals(2, secoes.size());
		assertTrue(secoes.get(1).isPreTextSection());
	}

	/** O id do PDI de uma instituição costuma ser igual ao de um plano de metas de outra. */
	@Test
	public void objetivosVemDosPlanosDoProprioPdi() {
		Company a = cenario.instituicao("A");
		Massa outra = new Massa(cenario, a, cenario.membro("gerente@a.edu.br", a, AccessLevels.MANAGER));
		outra.um(StructureLevelInstance.class);
		cenario.salvar(outra.novo(Plan.class));
		Company b = cenario.instituicao("B");
		User gerente = cenario.membro("gerente@b.edu.br", b, AccessLevels.MANAGER);
		Massa massa = new Massa(cenario, b, gerente).com("StructureLevel.objective", true)
				.com("StructureLevelInstance.name", "Objetivo da B")
				.com("DocumentAttribute.type", StrategicObjective.class.getCanonicalName());
		Long pdi = massa.um(PlanMacro.class).getId();
		assertNotNull("Existe um plano da A com o mesmo id", cenario.dao().exists(pdi, Plan.class));
		massa.um(StructureLevelInstance.class);
		massa.um(DocumentAttribute.class);
		cenario.em(cenario.dominio(b, "b.edu.br")).como(gerente);

		Resposta secao = cenario.executar(DocumentController.class, "getSectionAttributes", massa.um(DocumentSection.class).getId());
		assertTrue(secao.toString(), secao.sucesso());
		assertTrue(secao.toString(), secao.corpo().contains("Objetivo da B"));
		Resposta preenchidas = cenario.executar(DocumentController.class, "retrieveFilledSectionsByPlan", pdi);
		assertTrue(preenchidas.toString(), preenchidas.sucesso());
		cenario.executar(DocumentController.class, "exportDocument", "autor", "título", massa.um(DocumentSection.class).getId().toString());
		assertTrue(new String(cenario.arquivoDaResposta(), StandardCharsets.ISO_8859_1).startsWith("%PDF"));
	}
}
