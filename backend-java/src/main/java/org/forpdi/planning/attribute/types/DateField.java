package org.forpdi.planning.attribute.types;

import java.time.LocalTime;
import java.util.Date;

import org.forpdi.core.utils.BrazilianDate;
import org.forpdi.planning.attribute.AttributeType;
import org.forpdi.planning.attribute.AttributeTypeWrapper;

public class DateField extends AttributeType {

	private AttributeTypeWrapper wrapper = new DateWrapper();

	public final String WIDGET_NAME = "DateField";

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
		return "Data";
	}

	public static class DateWrapper extends TextField.Wrapper {
		@Override
		public boolean isDate() {
			return true;
		}

		@Override
		public String fromDatabaseDate(Date databaseValue) {
			return BrazilianDate.format(databaseValue);
		}

		/** A hora é a do momento, para que o prazo não se encerre no começo do próprio dia. */
		@Override
		public Date toDatabaseDate(String viewValue) {
			return Date.from(BrazilianDate.parse(viewValue).toInstant().plusNanos(LocalTime.now().toNanoOfDay()));
		}
	}

}
