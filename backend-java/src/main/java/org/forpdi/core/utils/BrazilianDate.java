package org.forpdi.core.utils;

import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Date;

import org.forpdi.core.abstractions.BusinessRuleException;

/**
 * Datas no formato dd/mm/aaaa. O formato padrão do Java para o Brasil mudou depois da versão 8,
 * por isso {@code GeneralUtils.DATE_FORMAT} e {@code GeneralUtils.parseDate} não servem.
 */
public final class BrazilianDate {

	private static final DateTimeFormatter INPUT = DateTimeFormatter.ofPattern("d/M/uuuu")
			.withResolverStyle(ResolverStyle.STRICT);

	private BrazilianDate() {
	}

	public static Date parse(String text) {
		try {
			return Date.from(LocalDate.parse(text == null ? "" : text.trim(), INPUT)
					.atStartOfDay(ZoneId.systemDefault()).toInstant());
		} catch (DateTimeParseException ex) {
			throw new BusinessRuleException("Data inválida. Use o formato dd/mm/aaaa.");
		}
	}

	public static String format(Date date) {
		return new SimpleDateFormat("dd/MM/yyyy").format(date);
	}
}
