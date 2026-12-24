package org.forpdi.core.company;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import org.junit.Test;

public class CompanyThemeFactoryTest {

	@Test
	public void temaDesconhecidoUsaOPadrao() {
		CompanyThemeFactory temas = CompanyThemeFactory.getInstance();
		assertSame(CompanyThemeFactory.getDefaultTheme(), temas.get("não existe"));
		CompanyTheme vermelho = temas.get(1);
		assertEquals(vermelho, temas.get(vermelho.getId()));
	}
}
