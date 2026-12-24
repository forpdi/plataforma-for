package org.forpdi.core.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.fail;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.stream.Collectors;
import java.util.stream.Stream;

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

	/** O formato dessa classe depende da versão do Java. */
	@Test
	public void ninguemUsaAsDatasDoGeneralUtils() throws IOException {
		try (Stream<Path> fontes = Files.walk(Paths.get("src/main/java"))) {
			for (Path fonte : fontes.filter(arquivo -> arquivo.toString().endsWith(".java")).collect(Collectors.toList())) {
				String texto = new String(Files.readAllBytes(fonte), StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
				assertFalse(fonte.toString(), texto.matches("(?s).*GeneralUtils\\.(DATE|parseDate).*"));
			}
		}
	}
}
