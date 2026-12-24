package org.forpdi.planning.attribute;

import java.util.Date;

public interface AttributeTypeWrapper {
	public String fromDatabase(String databaseValue);
	public String fromDatabaseNumerical(Double databaseValue);
	public String fromDatabaseDate(Date databaseValue);
	public String toDatabase(String viewValue);
	public Double toDatabaseNumerical(String viewValue);
	public Date toDatabaseDate(String viewValue);

	/** O valor gravado. O número só vale para os tipos numéricos: as importações o preenchiam também em outros. */
	default String fromDatabase(String value, Double number, Date date) {
		if (date != null) {
			return this.fromDatabaseDate(date);
		}
		return number != null && this.isNumerical() ? this.fromDatabaseNumerical(number) : this.fromDatabase(value);
	}

	public boolean isNumerical();
	public boolean isDate();
	
	public String prefix();
	public String suffix();
}
