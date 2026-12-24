package org.forpdi.core.user.auth;

import java.io.Serializable;

import jakarta.enterprise.context.SessionScoped;

/**
 * Única informação de autenticação guardada na sessão HTTP: o resumo do token.
 * Nível e permissões dependem da instituição de cada requisição e por isso são
 * calculados pelo {@link UserSession}.
 */
@SessionScoped
public class LoginState implements Serializable {
	private static final long serialVersionUID = 1L;

	private String tokenDigest;

	public String getTokenDigest() {
		return this.tokenDigest;
	}

	public void setTokenDigest(String tokenDigest) {
		this.tokenDigest = tokenDigest;
	}
}
