package org.forpdi.core.properties;

import java.util.Locale;
import java.util.ResourceBundle;

/**
 * Configurações do sistema. A ordem de busca é: variável de ambiente com o nome da
 * chave, variável em maiúsculas com sublinhados (smtp.password vira SMTP_PASSWORD),
 * propriedade da JVM e, por fim, o arquivo properties/system.properties.
 *
 * @author Renato Oliveira
 */
public final class SystemConfigs {

	private static final ResourceBundle BUNDLE = ResourceBundle.getBundle("properties.system");

	private SystemConfigs() {
	}

	public static String getConfig(String key) {
		String value = lookup(key);
		return value == null ? "???" + key + "???" : value;
	}

	/** Retorna o valor padrão se a chave não existir, estiver vazia ou não tiver sido filtrada pelo Maven. */
	public static String getConfig(String key, String defaultValue) {
		String value = lookup(key);
		return value == null || value.isEmpty() || value.startsWith("$" + "{") ? defaultValue : value;
	}

	/** O docker-compose.yml passa em branco o que não foi definido no .env. */
	private static String environment(String name) {
		String value = System.getenv(name);
		return value == null || value.isEmpty() ? null : value;
	}

	private static String lookup(String key) {
		String value = environment(key);
		if (value == null) {
			value = environment(key.replace('.', '_').toUpperCase(Locale.ROOT));
		}
		if (value == null) {
			value = System.getProperty(key);
		}
		if (value == null && BUNDLE.containsKey(key)) {
			value = BUNDLE.getString(key);
		}
		return value;
	}
}
