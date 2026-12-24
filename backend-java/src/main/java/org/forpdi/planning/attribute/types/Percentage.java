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

	public static class Wrapper extends NumberField.Wrapper {
		
		/** NumberFormat não pode ser compartilhado entre threads. */
		private static NumberFormat formatter() {
			NumberFormat format = NumberFormat.getPercentInstance(CoreMessages.DEFAULT_LOCALE);
			format.setMaximumFractionDigits(2);
			return format;
		}
		
		@Override
		public String fromDatabaseNumerical(Double databaseValue) {
			return formatter().format(databaseValue);
		}

		@Override
		public Double toDatabaseNumerical(String viewValue) {
			try {
				Double plain = parsePlain(viewValue);
				return plain != null ? plain / 100 : formatter().parse(viewValue).doubleValue();
			} catch(Exception ex) {
				throw new UnexpectedTypeException(ex);
			}
		}

	}
}
