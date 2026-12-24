package org.forpdi.planning.attribute.types;

import java.text.NumberFormat;
import java.text.ParseException;
import java.util.Date;
import java.util.regex.Pattern;

import jakarta.validation.UnexpectedTypeException;

import org.forpdi.core.properties.CoreMessages;
import org.forpdi.planning.attribute.AttributeType;
import org.forpdi.planning.attribute.AttributeTypeWrapper;

public class NumberField extends AttributeType {

	private AttributeTypeWrapper wrapper = new Wrapper();

	public final String WIDGET_NAME = "NumberField";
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
		return "Número";
	}

	public static class Wrapper implements AttributeTypeWrapper {

		private static final Pattern PLAIN = Pattern.compile("(\\d+|\\d{1,3}(\\.\\d{3})+)(,\\d+)?");

		/** @return o número digitado na tela, com vírgula e sem símbolo, ou null se não estiver nesse formato */
		protected static Double parsePlain(String viewValue) throws ParseException {
			String text = viewValue.trim();
			return PLAIN.matcher(text).matches() ? formatter().parse(text).doubleValue() : null;
		}
		
		/** NumberFormat não pode ser compartilhado entre threads. */
		private static NumberFormat formatter() {
			return NumberFormat.getNumberInstance(CoreMessages.DEFAULT_LOCALE);
		}
		
		@Override
		public String fromDatabase(String databaseValue) {
			return databaseValue;
		}

		@Override
		public String fromDatabaseNumerical(Double databaseValue) {
			return formatter().format(databaseValue);
		}

		@Override
		public String toDatabase(String viewValue) {
			return viewValue.trim();
		}
		@Override
		public Double toDatabaseNumerical(String viewValue) {
			try {
				return Double.valueOf(viewValue);
			} catch(Exception ex) {
				throw new UnexpectedTypeException(ex);
			}
		}

		@Override
		public String fromDatabaseDate(Date databaseValue) {
			return null;
		}

		@Override
		public Date toDatabaseDate(String viewValue) {
			return null;
		}
		
		@Override
		public boolean isNumerical() {
			return true;
		}
		@Override
		public boolean isDate() {
			return false;
		}
		
		@Override
		public String prefix() {
			return "";
		}
		@Override
		public String suffix() {
			return "";
		}

	}
}
