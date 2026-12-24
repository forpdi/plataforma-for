package org.forpdi.planning.attribute.types;

import java.text.NumberFormat;

import jakarta.validation.UnexpectedTypeException;

import org.forpdi.core.properties.CoreMessages;
import org.forpdi.planning.attribute.AttributeType;
import org.forpdi.planning.attribute.AttributeTypeWrapper;

public class Percentage extends AttributeType {

	private AttributeTypeWrapper wrapper = new Wrapper();

	public final String WIDGET_NAME = "Percentage";
	@Override
	public String getWidget() {
		return WIDGET_NAME;
	}
	
	@Override
	public AttributeTypeWrapper getWrapper() {
		return wrapper;
	}

	@Override
	public String getDisplayName() {
		return "Porcentagem";
	}

	/**
	 * As versões anteriores gravavam 0,05 para "5%".
	 *
	 * @return o número no formato atual, se este for um valor do formato antigo; senão, o próprio número
	 */
	public static Double upgrade(String type, String text, Double number) {
		if (!Percentage.class.getCanonicalName().equals(type) || number == null || number == 0 || text == null
				|| !text.trim().endsWith("%")) {
			return number;
		}
		try {
			double typed = new Wrapper().toDatabaseNumerical(text);
			return Math.abs(typed - number * 100) < 0.01 ? Double.valueOf(typed) : number;
		} catch (UnexpectedTypeException ex) {
			return number;
		}
	}

	public static class Wrapper extends NumberField.Wrapper {
		
		/** NumberFormat não pode ser compartilhado entre threads. */
		private static NumberFormat formatter() {
			NumberFormat format = NumberFormat.getPercentInstance(CoreMessages.DEFAULT_LOCALE);
			format.setMaximumFractionDigits(2);
			return format;
		}
		
		/** O número é gravado como foi digitado: 5 em "5%", como nas metas geradas e nas colunas de tabela. */
		@Override
		public String fromDatabaseNumerical(Double databaseValue) {
			return formatter().format(databaseValue / 100);
		}

		@Override
		public Double toDatabaseNumerical(String viewValue) {
			try {
				Double plain = parsePlain(viewValue.replaceFirst("\\s*%\\s*$", ""));
				return plain != null ? plain : formatter().parse(viewValue).doubleValue() * 100;
			} catch(Exception ex) {
				throw new UnexpectedTypeException(ex);
			}
		}

	}
}
