package org.forpdi.core.user.auth;

import java.security.SecureRandom;

import org.apache.commons.codec.binary.Hex;
import org.apache.commons.codec.digest.DigestUtils;

/**
 * Tokens de acesso, convite e recuperação de senha. O banco guarda apenas o
 * resumo, para que um vazamento de dados não entregue tokens utilizáveis.
 */
public final class SecureTokens {

	private static final int TOKEN_BYTES = 32;
	private static final SecureRandom RANDOM = new SecureRandom();

	private SecureTokens() {
	}

	public static String generate() {
		byte[] bytes = new byte[TOKEN_BYTES];
		RANDOM.nextBytes(bytes);
		return Hex.encodeHexString(bytes);
	}

	public static String digest(String token) {
		return DigestUtils.sha256Hex(token);
	}
}
