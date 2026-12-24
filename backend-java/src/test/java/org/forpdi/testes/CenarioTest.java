package org.forpdi.testes;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.forpdi.core.company.Company;
import org.forpdi.core.company.CompanyController;
import org.forpdi.core.user.UserController;
import org.forpdi.core.user.authz.AccessLevels;
import org.junit.Rule;
import org.junit.Test;

public class CenarioTest {

	@Rule
	public Cenario cenario = new Cenario();

	@Test
	public void aplicaONivelDeAcessoERespondeEmJson() {
		Company company = cenario.instituicao("Universidade A");
		cenario.em(cenario.dominio(company, "a.edu.br"));

		assertEquals(401, cenario.anonimo().executar(CompanyController.class, "retrieveCompany", company.getId()).status());
		assertEquals(401, cenario.como(cenario.membro("ana@a.edu.br", company, AccessLevels.COLABORATOR))
				.executar(CompanyController.class, "retrieveCompany", company.getId()).status());

		Resposta resposta = cenario.como(cenario.usuario("raiz@a.edu.br", AccessLevels.SYSTEM_ADMIN))
				.executar(CompanyController.class, "retrieveCompany", company.getId());
		assertTrue(resposta.toString(), resposta.sucesso());
		assertEquals("Universidade A", resposta.dados().getAsJsonObject().get("name").getAsString());
	}

	@Test
	public void listaUsuariosDaInstituicaoAtual() {
		Company a = cenario.instituicao("A");
		cenario.membro("bia@b.edu.br", cenario.instituicao("B"), AccessLevels.COLABORATOR);
		cenario.em(cenario.dominio(a, "a.edu.br"));

		Resposta resposta = cenario.como(cenario.membro("ana@a.edu.br", a, AccessLevels.COMPANY_ADMIN))
				.executar(UserController.class, "listUsers", 1, 10);
		assertTrue(resposta.toString(), resposta.sucesso());
		assertEquals(1, resposta.json().get("total").getAsInt());
	}
}
