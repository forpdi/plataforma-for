package org.forpdi.system;

import static org.junit.Assert.assertEquals;

import org.forpdi.testes.Cenario;
import org.junit.Rule;
import org.junit.Test;

public class IndexControllerTest {

	@Rule
	public Cenario cenario = new Cenario();

	/** A rota não tem página própria: antes, respondia com um erro interno. */
	@Test
	public void raizDaApiNaoExiste() {
		assertEquals(404, cenario.anonimo().executar(IndexController.class, "index").status());
	}
}
