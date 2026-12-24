package org.forpdi.planning.attribute.types;

import java.text.NumberFormat;

import jakarta.validation.UnexpectedTypeException;

import org.forpdi.core.properties.CoreMessages;
import org.forpdi.planning.attribute.AttributeType;
import org.forpdi.planning.attribute.AttributeTypeWrapper;

public class Currency extends AttributeType {

	private AttributeTypeWrapper wrapper = new Wrapper();

	public final String WIDGET_NAME = "Currency";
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
		return "Monetário";
	}

	public static class Wrapper extends NumberField.Wrapper {
		
		private static final char NO_BREAK_SPACE = (char) 0xA0;

		/** NumberFormat não pode ser compartilhado entre threads. */
		private static NumberFormat formatter() {
			return NumberFormat.getCurrencyInstance(CoreMessages.DEFAULT_LOCALE);
		}
		
		@Override
		public String fromDatabaseNumerical(Double databaseValue) {
			return formatter().format(databaseValue);
		}

		@Override
		public Double toDatabaseNumerical(String viewValue) {
			try {
				Double plain = parsePlain(viewValue);
				if (plain != null) {
					return plain;
				}
				// O Java 9 passou a separar o "R$" com um espaço que não quebra a linha.
				return formatter().parse(viewValue.trim().replace(' ', NO_BREAK_SPACE)).doubleValue();
			} catch(Exception ex) {
				throw new UnexpectedTypeException(ex);
			}
		}

	}
}
