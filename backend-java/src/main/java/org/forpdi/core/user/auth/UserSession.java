package org.forpdi.core.user.auth;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.forpdi.core.user.User;
import org.forpdi.core.user.UserBS;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.core.user.authz.UserPermission;

/**
 * Usuário autenticado na requisição atual. O token, o vínculo com a instituição,
 * o nível e as permissões são conferidos no banco a cada requisição, para que o
 * acesso obtido em uma instituição não valha em outra e para que bloqueios e
 * mudanças de permissão tenham efeito imediato.
 *
 * @author Rodrigo Freitas
 */
@RequestScoped
public class UserSession {

	@Inject private LoginState state;
	@Inject private UserBS bs;
	@Inject private HttpServletRequest request;
	@Inject private HttpServletResponse response;

	private boolean loaded = false;
	private UserAccessToken accessToken;
	private List<String> permissions = Collections.emptyList();
	private int accessLevel = AccessLevels.NONE.getLevel();

	public void login(UserAccessToken token) {
		this.bind(token.getToken());
		AccessCookie.write(this.request, this.response, token);
		this.reset();
	}

	/** Associa o token à sessão HTTP, com um id novo para impedir a fixação de sessão. */
	private void bind(String digest) {
		this.request.getSession();
		this.request.changeSessionId();
		this.state.setTokenDigest(digest);
	}

	public void logout() {
		String digest = this.state.getTokenDigest();
		if (digest != null) {
			this.bs.revokeToken(digest);
			this.state.setTokenDigest(null);
		}
		// A sessão HTTP pode ter expirado antes do token, que continua no cookie.
		String rawToken = AccessCookie.read(this.request);
		if (rawToken != null) {
			this.bs.revokeToken(SecureTokens.digest(rawToken));
		}
		AccessCookie.clear(this.request, this.response);
		this.reset();
	}

	private void reset() {
		this.loaded = false;
		this.accessToken = null;
		this.permissions = Collections.emptyList();
		this.accessLevel = AccessLevels.NONE.getLevel();
	}

	private void load() {
		if (this.loaded) {
			return;
		}
		this.loaded = true;
		String digest = this.state.getTokenDigest();
		UserAccessToken token = digest == null ? this.restore() : this.bs.retrieveValidToken(digest);
		if (token == null) {
			this.state.setTokenDigest(null);
			return;
		}
		int level = this.bs.retrieveAccessLevel(token.getUser());
		if (level <= AccessLevels.NONE.getLevel()) {
			return;
		}
		this.accessToken = token;
		this.accessLevel = level;
		this.permissions = new ArrayList<String>();
		for (UserPermission permission : this.bs.retrievePermissions(token.getUser())) {
			this.permissions.add(permission.getPermission());
		}
	}

	/** A sessão HTTP expirou, mas o navegador ainda tem o cookie de acesso. */
	private UserAccessToken restore() {
		String rawToken = AccessCookie.read(this.request);
		UserAccessToken token = rawToken == null ? null
				: this.bs.retrieveValidToken(SecureTokens.digest(rawToken));
		if (token != null) {
			this.bind(token.getToken());
		}
		return token;
	}

	public boolean isLogged() {
		this.load();
		return this.accessToken != null;
	}

	public int getAccessLevel() {
		this.load();
		return this.accessLevel;
	}

	public List<String> getPermissions() {
		this.load();
		return this.permissions;
	}

	/** @return o usuário autenticado, ou null se não houver */
	public User getUser() {
		this.load();
		return this.accessToken == null ? null : this.accessToken.getUser();
	}

	public UserAccessToken getToken() {
		this.load();
		return this.accessToken;
	}
}
