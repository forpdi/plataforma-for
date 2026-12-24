package org.forpdi.core.properties;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Collections;
import java.util.ResourceBundle;

import org.junit.Test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import br.com.caelum.vraptor.validator.I18nMessage;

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

	/** Sem o texto, a pessoa veria a própria chave entre interrogações. */
	@Test
	public void mensagensDoVRaptorTemTexto() {
		ResourceBundle textos = ResourceBundle.getBundle("properties.messages", CoreMessages.DEFAULT_LOCALE);
		for (String chave : new String[] { "file.upload.exception", "is_not_a_valid_boolean", "is_not_a_valid_character",
				"is_not_a_valid_date", "is_not_a_valid_enum_value", "is_not_a_valid_integer", "is_not_a_valid_number" }) {
			assertFalse(chave, textos.getString(chave).isEmpty());
		}
		String limite = new I18nMessage("upload", "file.limit.exceeded", 6000000L, 5242880L) {
			{
				setBundle(textos);
			}
		}.getMessage();
		assertTrue(limite, limite.matches("O arquivo passa do limite de 5.242.880 bytes."));
	}
}
