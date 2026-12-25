package org.forpdi.core.user.auth;

/** Regras mínimas para as senhas escolhidas pelos usuários. */
public final class PasswordPolicy {

	/** A senha que as versões anteriores davam ao administrador e publicavam no README. */
	public static final String PUBLISHED = "12345";

	public static final int MIN_LENGTH = 8;
	/** Limita o custo de calcular o hash de entradas enormes. */
	public static final int MAX_LENGTH = 128;

	private PasswordPolicy() {
	}

	/**
	 * @return a mensagem de erro, ou null se a senha for aceita
	 */
	public static String validate(String password) {
		if (password == null || password.trim().isEmpty()) {
			return "A senha não pode ser vazia.";
		}
		if (password.length() < MIN_LENGTH) {
			return "A senha deve ter pelo menos " + MIN_LENGTH + " caracteres.";
		}
		if (password.length() > MAX_LENGTH) {
			return "A senha deve ter no máximo " + MAX_LENGTH + " caracteres.";
		}
		return null;
	}
}
