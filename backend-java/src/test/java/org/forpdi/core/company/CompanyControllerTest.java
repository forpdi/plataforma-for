package org.forpdi.core.company;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Resposta;
import org.junit.Rule;
import org.junit.Test;

public class CompanyControllerTest {

	@Rule
	public Cenario cenario = new Cenario();

	@Test
	public void todosOsCamposDaTelaSaoGravados() {
		Company a = cenario.instituicao("A");
		User raiz = cenario.usuario("raiz@forpdi.org", AccessLevels.SYSTEM_ADMIN);
		cenario.em(cenario.dominio(a, "a.edu.br")).como(raiz);
		Resposta resposta = cenario.enviarJson(CompanyController.class, "updateCompany", "{\"company\":{\"id\":" + a.getId()
				+ ",\"name\":\"Nova\",\"description\":\"Descrição\",\"localization\":\"Lavras/MG\",\"logo\":\"/upload/a.png\","
				+ "\"showDashboard\":false,\"showMaturity\":false,\"showBudgetElement\":false}}");
		assertTrue(resposta.toString(), resposta.sucesso());
		cenario.novaRequisicao();
		Company gravada = cenario.dao().exists(a.getId(), Company.class);
		assertEquals("Nova", gravada.getName());
		assertEquals("Descrição", gravada.getDescription());
		assertEquals("Lavras/MG", gravada.getLocalization());
		assertEquals("/upload/a.png", gravada.getLogo());
		assertTrue(!gravada.isShowDashboard() && !gravada.isShowMaturity() && !gravada.isShowBudgetElement());
	}
}
