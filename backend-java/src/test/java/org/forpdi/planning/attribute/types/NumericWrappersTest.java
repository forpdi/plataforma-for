package org.forpdi.planning.attribute.types;

import static org.junit.Assert.assertEquals;

import java.util.stream.IntStream;

import org.forpdi.planning.attribute.AttributeTypeWrapper;
import org.forpdi.planning.attribute.types.enums.FormatValue;
import org.junit.Test;

public class NumericWrappersTest {

	private static final double DELTA = 0.0001;

	@Test
	public void moedaAceitaOFormatoAntigoEONovo() {
		AttributeTypeWrapper moeda = new Currency().getWrapper();
		assertEquals(1234.56, moeda.toDatabaseNumerical("R$ 1.234,56"), DELTA);
		assertEquals(1234.56, moeda.toDatabaseNumerical("R$" + (char) 0xA0 + "1.234,56"), DELTA);
		assertEquals(1234.56, moeda.toDatabaseNumerical(moeda.fromDatabaseNumerical(1234.56)), DELTA);
	}

	@Test
	public void usoSimultaneoNaoMisturaOsValores() {
		AttributeTypeWrapper total = new TotalField().getWrapper();
		IntStream.range(0, 20000).parallel().forEach(numero -> {
			assertEquals(numero, total.toDatabaseNumerical(total.fromDatabaseNumerical((double) numero)), DELTA);
			assertEquals(numero + " hrs", FormatValue.HOURS.format(String.valueOf(numero)).replace(".", ""));
		});
	}
}
