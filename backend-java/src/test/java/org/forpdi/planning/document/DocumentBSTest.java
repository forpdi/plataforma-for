package org.forpdi.planning.document;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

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
}
