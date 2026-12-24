package org.forpdi.core.jobs;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import org.forpdi.core.user.auth.SecureTokens;

/** Segredo gerado a cada inicialização, conhecido apenas por esta JVM. */
public final class InternalTaskKey {

	public static final String HEADER = "X-Tarefa-Interna";
	/** Id do domínio em nome do qual a tarefa é executada. */
	public static final String DOMAIN_HEADER = "X-Tarefa-Interna-Dominio";
	private static final String KEY = SecureTokens.generate();

	private InternalTaskKey() {
	}

	static String value() {
		return KEY;
	}

	public static boolean matches(String candidate) {
		return candidate != null && MessageDigest.isEqual(KEY.getBytes(StandardCharsets.US_ASCII),
				candidate.getBytes(StandardCharsets.US_ASCII));
	}
}
