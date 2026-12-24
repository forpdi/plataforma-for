package org.forpdi.core.user.auth;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

import br.com.caelum.vraptor.boilerplate.util.CryptManager;

/**
 * Hash de senhas com PBKDF2-HMAC-SHA256 e salt aleatório por usuário. Também
 * confere os hashes antigos (SHA-256 com salt fixo), que devem ser refeitos no
 * próximo login.
 */
public final class PasswordHasher {

	private static final String PREFIX = "pbkdf2-sha256";
	private static final int ITERATIONS = 600000;
	private static final int SALT_BYTES = 16;
	private static final int HASH_BITS = 256;
	private static final SecureRandom RANDOM = new SecureRandom();
	/** Usado para gastar o mesmo tempo quando o usuário não existe. */
	private static final String DUMMY = hash("senha-inexistente");

	private PasswordHasher() {
	}

	public static String hash(String password) {
		byte[] salt = new byte[SALT_BYTES];
		RANDOM.nextBytes(salt);
		Base64.Encoder encoder = Base64.getEncoder().withoutPadding();
		return PREFIX + "$" + ITERATIONS + "$" + encoder.encodeToString(salt) + "$"
				+ encoder.encodeToString(derive(password, salt, ITERATIONS));
	}

	/** Confere a senha em tempo constante. Aceita hash nulo, para usuários sem senha ou inexistentes. */
	public static boolean matches(String password, String stored) {
		if (password == null || password.isEmpty()) {
			return false;
		}
		if (stored == null || stored.isEmpty()) {
			matches(password, DUMMY);
			return false;
		}
		if (needsRehash(stored)) {
			matches(password, DUMMY);
			return matchesLegacy(password, stored);
		}
		String[] parts = stored.split("\\$");
		if (parts.length != 4) {
			return false;
		}
		Base64.Decoder decoder = Base64.getDecoder();
		return MessageDigest.isEqual(decoder.decode(parts[3]),
				derive(password, decoder.decode(parts[2]), Integer.parseInt(parts[1])));
	}

	/** Indica se o hash usa o formato antigo. */
	public static boolean needsRehash(String stored) {
		return stored != null && !stored.startsWith(PREFIX + "$");
	}

	private static boolean matchesLegacy(String password, String stored) {
		try {
			return MessageDigest.isEqual(CryptManager.passwordHash(password).getBytes(StandardCharsets.US_ASCII),
					stored.getBytes(StandardCharsets.US_ASCII));
		} catch (IllegalArgumentException | IndexOutOfBoundsException ex) {
			// O hash antigo usa replaceAll e não aceita senhas com $ ou barra invertida.
			return false;
		}
	}

	private static byte[] derive(String password, byte[] salt, int iterations) {
		try {
			return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
					.generateSecret(new PBEKeySpec(password.toCharArray(), salt, iterations, HASH_BITS)).getEncoded();
		} catch (GeneralSecurityException ex) {
			throw new IllegalStateException("PBKDF2 indisponível na JVM.", ex);
		}
	}
}
