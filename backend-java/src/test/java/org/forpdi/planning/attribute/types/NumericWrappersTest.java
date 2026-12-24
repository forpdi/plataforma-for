package org.forpdi.planning.attribute.types;

import static org.junit.Assert.assertEquals;

import java.util.stream.IntStream;

import org.forpdi.planning.attribute.AttributeTypeWrapper;
import org.forpdi.planning.attribute.types.enums.FormatValue;
import org.junit.Test;

public class NumericWrappersTest {

	private static final double DELTA = 0.0001;

	@Test
	public void usoSimultaneoNaoMisturaOsValores() {
		AttributeTypeWrapper total = new TotalField().getWrapper();
		IntStream.range(0, 20000).parallel().forEach(numero -> {
			assertEquals(numero, total.toDatabaseNumerical(total.fromDatabaseNumerical((double) numero)), DELTA);
			assertEquals(numero + " hrs", FormatValue.HOURS.format(String.valueOf(numero)).replace(".", ""));
		});
	}
}
