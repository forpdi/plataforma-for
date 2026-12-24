package org.forpdi.planning.plan;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.forpdi.core.company.Company;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.planning.structure.Structure;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.forpdi.testes.Resposta;
import org.junit.Rule;
import org.junit.Test;

public class PlanControllerTest {

	@Rule
	public Cenario cenario = new Cenario();

	/** A tela enviava a estrutura 1 quando só havia uma para escolher, e ela pode ser de outra instituição. */
	@Test
	public void planoDeMetasSoUsaEstruturaDaInstituicao() {
		Company a = cenario.instituicao("A");
		Company b = cenario.instituicao("B");
		User gerente = cenario.membro("gerente@b.edu.br", b, AccessLevels.MANAGER);
		Structure deOutra = new Massa(cenario, a, gerente).um(Structure.class);
		Massa massa = new Massa(cenario, b, gerente);
		Plan plano = massa.novo(Plan.class);
		plano.setParent(massa.um(PlanMacro.class));
		cenario.em(cenario.dominio(b, "b.edu.br")).como(gerente);

		plano.setStructure(deOutra);
		Resposta recusa = cenario.executar(PlanController.class, "savePlan", plano);
		assertEquals(recusa.toString(), 400, recusa.status());
		assertTrue(recusa.toString(), recusa.corpo().contains("Estrutura inexistente"));

		cenario.novaRequisicao();
		plano.setStructure(massa.um(Structure.class));
		Resposta criado = cenario.executar(PlanController.class, "savePlan", plano);
		assertTrue(criado.toString(), criado.sucesso());
	}
}
