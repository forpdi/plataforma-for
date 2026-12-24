package org.forpdi.planning.attribute.types;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.text.Format;
import java.util.stream.IntStream;

import org.forpdi.planning.attribute.AttributeInstance;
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

	/** As importações das versões anteriores gravavam o id do responsável também como número. */
	@Test
	public void oNumeroSoValeParaTiposNumericos() {
		assertEquals("7", new ResponsibleField().getWrapper().fromDatabase("7", 9.0, null));
		assertEquals("9", new SelectPlan().getWrapper().fromDatabase("7", 9.0, null));
		assertEquals("7", new SelectPlan().getWrapper().fromDatabase("7", null, null));
		assertEquals("5,5%", new Percentage().getWrapper().fromDatabase("5", 5.5, null));
		assertEquals("01/02/2026", new DateField().getWrapper().fromDatabase("x", null, java.sql.Date.valueOf("2026-02-01")));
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
	public void porcentagemDoFormatoAntigoEhReconhecida() {
		String tipo = Percentage.class.getCanonicalName();
		assertEquals(5, Percentage.upgrade(tipo, "5%", 0.05), DELTA);
		assertEquals(100, Percentage.upgrade(tipo, "100%", 1.0), DELTA);
		assertEquals("O texto era arredondado", 12.5, Percentage.upgrade(tipo, "12%", 0.125), DELTA);
		assertEquals("Só converte uma vez", 0.6, Percentage.upgrade(tipo, "1%", Percentage.upgrade(tipo, "1%", 0.006)), DELTA);
		assertEquals("Meta gerada, regravada pela tela antiga", 10, Percentage.upgrade(tipo, "1.000%", 10.0), DELTA);
		assertEquals("Gravada pela versão atual", 0.4, Percentage.upgrade(tipo, "0,4%", 0.4), DELTA);
		assertEquals("Gravada pela versão atual", 0.004, Percentage.upgrade(tipo, "0,004%", 0.004), DELTA);
		assertEquals("Já convertida", 5, Percentage.upgrade(tipo, "5%", 5.0), DELTA);
		assertEquals("Já convertida", 1, Percentage.upgrade(tipo, "1%", 1.0), DELTA);
		assertEquals("Digitada na tela atual", 0.05, Percentage.upgrade(tipo, "0,05", 0.05), DELTA);
		assertEquals("Outro tipo", 0.05, Percentage.upgrade(NumberField.class.getCanonicalName(), "5%", 0.05), DELTA);
		assertEquals(0.05, Percentage.upgrade(tipo, "a definir %", 0.05), DELTA);
		assertNull(Percentage.upgrade(tipo, "5%", null));
	}

	/** O PDF e a tela procuram o plano por este valor. */
	@Test
	public void idDoPlanoNaoTemSeparadorDeMilhar() {
		assertEquals("1234", new SelectPlan().getWrapper().fromDatabaseNumerical(1234.0));
		assertEquals(1234, new SelectPlan().getWrapper().toDatabaseNumerical("1234"), DELTA);
	}

	/** O texto pode ter vírgula, ponto ou símbolo, conforme a tela em que foi digitado. */
	@Test
	public void valorDaMetaEhFormatadoPeloNumero() {
		AttributeInstance valor = new AttributeInstance();
		for (String texto : new String[] { "1234,56", "1.234,56", "1234.56", "R$ 1.234,56" }) {
			valor.setValue(texto);
			valor.setValueAsNumber(1234.56);
			assertEquals(FormatValue.NUMERIC.format("1234.56"), FormatValue.NUMERIC.format(valor));
		}
		valor.setValueAsNumber(null);
		valor.setValue("5,5");
		assertEquals(FormatValue.PERCENTAGE.format("5.5"), FormatValue.PERCENTAGE.format(valor));
		valor.setValue("a definir");
		assertEquals("a definir", FormatValue.PERCENTAGE.format(valor));
		valor.setValue(null);
		assertEquals("", FormatValue.PERCENTAGE.format(valor));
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
