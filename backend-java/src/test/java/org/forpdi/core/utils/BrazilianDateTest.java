package org.forpdi.core.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import org.forpdi.core.abstractions.BusinessRuleException;
import org.junit.Test;

public class BrazilianDateTest {

	@Test
	public void leEEscreveNoFormatoBrasileiro() {
		assertEquals("01/01/1980", BrazilianDate.format(BrazilianDate.parse("01/01/1980")));
		assertEquals("29/02/2024", BrazilianDate.format(BrazilianDate.parse("29/2/2024")));
	}

	@Test
	public void recusaDatasInvalidas() {
		for (String texto : new String[] { null, "", "31/02/2020", "1980-01-01", "01/01/80", "31 de dez. de 1969" }) {
			try {
				BrazilianDate.parse(texto);
				fail("Aceitou " + texto);
			} catch (BusinessRuleException ex) {
				assertEquals("Data inválida. Use o formato dd/mm/aaaa.", ex.getMessage());
			}
		}
	}
}
