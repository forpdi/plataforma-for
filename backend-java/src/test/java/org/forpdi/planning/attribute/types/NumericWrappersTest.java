package org.forpdi.planning.attribute.types;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.text.Format;
import java.util.stream.IntStream;

import org.forpdi.planning.attribute.AttributeType;
import org.forpdi.planning.attribute.AttributeTypeWrapper;
import org.forpdi.planning.attribute.types.enums.FormatValue;
import org.junit.Test;

import jakarta.validation.UnexpectedTypeException;

public class NumericWrappersTest {

	private static final double DELTA = 0.0001;

	@Test
	public void moedaAceitaOFormatoAntigoEONovo() {
		AttributeTypeWrapper moeda = new Currency().getWrapper();
		assertEquals(1234.56, moeda.toDatabaseNumerical("R$ 1.234,56"), DELTA);
		assertEquals(1234.56, moeda.toDatabaseNumerical("R$" + (char) 0xA0 + "1.234,56"), DELTA);
		assertEquals(1234.56, moeda.toDatabaseNumerical(moeda.fromDatabaseNumerical(1234.56)), DELTA);
	}

	/** A tela só deixa digitar números e vírgula. */
	@Test
	public void moedaEPorcentagemAceitamONumeroDigitadoNaTela() {
		AttributeTypeWrapper moeda = new Currency().getWrapper();
		assertEquals(5, moeda.toDatabaseNumerical("5"), DELTA);
		assertEquals(1234.56, moeda.toDatabaseNumerical("1234,56"), DELTA);
		assertEquals(1234.56, moeda.toDatabaseNumerical("1.234,56"), DELTA);
		AttributeTypeWrapper porcentagem = new Percentage().getWrapper();
		assertEquals(5, porcentagem.toDatabaseNumerical("5"), DELTA);
		assertEquals(5.5, porcentagem.toDatabaseNumerical("5,5 %"), DELTA);
		assertEquals(-5, porcentagem.toDatabaseNumerical("-5%"), DELTA);
		assertEquals("5,5%", porcentagem.fromDatabaseNumerical(porcentagem.toDatabaseNumerical("5,5")));
		for (AttributeTypeWrapper tipo : new AttributeTypeWrapper[] { moeda, porcentagem }) {
			for (String invalido : new String[] { "", "x", "12.34", "1,2,3" }) {
				try {
					tipo.toDatabaseNumerical(invalido);
				} catch (UnexpectedTypeException esperada) {
					continue;
				}
				fail("Aceitou " + invalido);
			}
		}
	}

	@Test
	public void usoSimultaneoNaoMisturaOsValores() {
		AttributeTypeWrapper total = new TotalField().getWrapper();
		IntStream.range(0, 20000).parallel().forEach(numero -> {
			assertEquals(numero, total.toDatabaseNumerical(total.fromDatabaseNumerical((double) numero)), DELTA);
			assertEquals(numero + " hrs", FormatValue.HOURS.format(String.valueOf(numero)).replace(".", ""));
		});
	}

	@Test
	public void nenhumTipoGuardaUmFormatadorCompartilhado() throws Exception {
		for (AttributeType tipo : new AttributeType[] { new NumberField(), new TotalField(), new SelectPlan(),
				new Currency(), new Percentage() }) {
			for (Class<?> classe = tipo.getWrapper().getClass(); classe != Object.class; classe = classe.getSuperclass()) {
				for (Field campo : classe.getDeclaredFields()) {
					assertFalse(campo.toString(), Format.class.isAssignableFrom(campo.getType()));
				}
			}
		}
		assertTrue("Os formatadores de FormatValue são do enum", Modifier
				.isSynchronized(FormatValue.class.getMethod("format", String.class).getModifiers()));
	}
}
