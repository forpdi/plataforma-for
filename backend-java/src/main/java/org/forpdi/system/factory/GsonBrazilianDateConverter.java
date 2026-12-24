package org.forpdi.system.factory;

import java.lang.reflect.Type;
import java.text.SimpleDateFormat;
import java.util.Date;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.Dependent;
import jakarta.enterprise.inject.Alternative;
import jakarta.interceptor.Interceptor;

import org.jboss.logging.Logger;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSerializationContext;
import com.google.gson.JsonSerializer;

import br.com.caelum.vraptor.serialization.gson.DateGsonConverter;

@Dependent
@Alternative
@Priority(Interceptor.Priority.APPLICATION)
public class GsonBrazilianDateConverter extends DateGsonConverter
		implements JsonDeserializer<Date>, JsonSerializer<Date> {

	private static final Logger LOG = Logger.getLogger(GsonBrazilianDateConverter.class);

	// SimpleDateFormat não pode ser compartilhado entre threads: crie um a cada uso.
	private static final String DATETIME_PATTERN = "dd/MM/yyyy HH:mm:ss";
	private static final String DATE_PATTERN = "dd/MM/yyyy";

	@Override
	public JsonElement serialize(Date date, Type typeOfSrc, JsonSerializationContext context) {
		String dateString = new SimpleDateFormat(DATETIME_PATTERN).format(date);
		return new JsonPrimitive(dateString);
	}

	@Override
	public Date deserialize(JsonElement json, Type typeOfT, JsonDeserializationContext context)
			throws JsonParseException {
		final String dateString = json.getAsString();
		try {
			return new SimpleDateFormat(DATETIME_PATTERN).parse(dateString);
		} catch (Exception e) {
			try {
				return new SimpleDateFormat(DATE_PATTERN).parse(dateString);
			} catch (Exception e2) {
				LOG.errorf(e2, "Can't deserialize date field: %s", dateString);
				return null;
			}
		}
	}
}
