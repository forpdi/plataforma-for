package org.forpdi.core.user.auth;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import javax.enterprise.context.RequestScoped;
import javax.inject.Inject;
import javax.servlet.http.HttpServletRequest;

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

	private boolean loaded = false;
	private UserAccessToken accessToken;
	private List<String> permissions = Collections.emptyList();
	private int accessLevel = AccessLevels.NONE.getLevel();

	public void login(UserAccessToken token) {
		// Troca o id da sessão HTTP para impedir a fixação de sessão.
		this.request.getSession();
		this.request.changeSessionId();
		this.state.setTokenDigest(token.getToken());
		this.reset();
		this.load();
		if (this.accessToken != null) {
			this.accessToken = token;
		}
	}

	public void logout() {
		String digest = this.state.getTokenDigest();
		if (digest != null) {
			this.bs.revokeToken(digest);
			this.state.setTokenDigest(null);
		}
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
		if (digest == null) {
			return;
		}
		UserAccessToken token = this.bs.retrieveValidToken(digest);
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
