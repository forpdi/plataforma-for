package org.forpdi.planning.attribute.types.enums;

import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;

public enum Periodicity {

	DAILY(1, "Diária", Calendar.DAY_OF_MONTH, 1),
	WEEKLY(2, "Semanal", Calendar.WEEK_OF_YEAR, 1),
	FORTNIGHTLY(3, "Quinzenal", Calendar.DAY_OF_MONTH, 15),
	MONTHLY(4, "Mensal", Calendar.MONTH, 1),
	BIMONTHLY(5, "Bimestral", Calendar.MONTH, 2),
	QUARTERLY(6, "Trimestral", Calendar.MONTH, 3),
	SEMIANNUAL(7, "Semestral", Calendar.MONTH, 6),
	ANNUAL(8, "Anual", Calendar.YEAR, 1),
	BIENNIAL(9, "Bienal", Calendar.YEAR, 2);

	private final Integer value;
	private final String name;
	private final int field;
	private final int amount;

	private Periodicity(Integer value, String name, int field, int amount) {
		this.value = value;
		this.name = name;
		this.field = field;
		this.amount = amount;
	}

	/** @return a periodicidade com o nome gravado no atributo, ou null se ele não for reconhecido */
	public static Periodicity byName(String name) {
		for (Periodicity periodicity : values()) {
			if (periodicity.name.equals(name)) {
				return periodicity;
			}
		}
		return null;
	}

	/** Fim do período que começa na data informada. */
	public Date endOf(Date begin) {
		GregorianCalendar calendar = new GregorianCalendar();
		calendar.setTime(begin);
		calendar.add(this.field, this.amount);
		return calendar.getTime();
	}

	/** Informa se o intervalo tem mais períodos do que o limite. */
	public boolean exceeds(int limit, Date begin, Date end) {
		Date current = begin;
		for (int i = 0; i < limit; i++) {
			current = this.endOf(current);
			if (!current.before(end)) {
				return false;
			}
		}
		return true;
	}

	public Integer getValue() {
		return value;
	}

	public String getName() {
		return name;
	}
}
