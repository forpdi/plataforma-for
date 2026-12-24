package org.forpdi.core.properties;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.util.Collections;

import org.junit.Test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

public class CoreMessagesTest {

	@Test
	public void mensagemPersonalizadaNaoSaiDoTextoNoJavaScript() {
		for (String texto : new String[] { "\\'};fim();//", "duas\nlinhas", "</script><b>", "aspas \" e '" }) {
			CoreMessages mensagens = new CoreMessages(CoreMessages.DEFAULT_LOCALE);
			mensagens.setOverlay(Collections.singletonMap("label.email", texto));
			String json = mensagens.getJSONMessages();
			JsonObject lido = new JsonParser().parse(json).getAsJsonObject();
			assertEquals(texto, lido.get("label.email").getAsString());
			assertFalse(json.contains("<"));
			assertFalse(json.contains("\n"));
		}
	}
}
