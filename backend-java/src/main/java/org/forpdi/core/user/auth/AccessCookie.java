package org.forpdi.core.user.auth;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.forpdi.core.properties.SystemConfigs;

/**
 * Cookie que mantém o usuário conectado depois que a sessão HTTP expira. Os scripts
 * da página não têm acesso a ele e os navegadores não o enviam a partir de outros sites.
 */
public final class AccessCookie {

	static final String NAME = "plataforma_for_acesso";

	private AccessCookie() {
	}

	/**
	 * Os cookies só trafegam por HTTPS. Uma instalação sem HTTPS precisa definir a
	 * configuração session.cookie.secure como false.
	 */
	public static boolean isSecure() {
		return !"false".equalsIgnoreCase(SystemConfigs.getConfig("session.cookie.secure", "true"));
	}

	static void write(HttpServletRequest request, HttpServletResponse response, UserAccessToken token) {
		long seconds = (token.getExpiration().getTime() - System.currentTimeMillis()) / 1000;
		add(request, response, token.getRawToken(), Math.max(0, seconds));
	}

	static void clear(HttpServletRequest request, HttpServletResponse response) {
		add(request, response, "", 0);
	}

	/** Monta o cabeçalho à mão porque a API de cookies do Servlet não tem o atributo SameSite. */
	private static void add(HttpServletRequest request, HttpServletResponse response, String value, long maxAge) {
		String path = request.getContextPath() == null || request.getContextPath().isEmpty() ? "/"
				: request.getContextPath();
		response.addHeader("Set-Cookie", NAME + "=" + value + "; Path=" + path + "; Max-Age=" + maxAge
				+ "; HttpOnly; SameSite=Strict" + (isSecure() ? "; Secure" : ""));
	}

	/** @return o token recebido, ou null se não houver */
	static String read(HttpServletRequest request) {
		Cookie[] cookies = request.getCookies();
		if (cookies != null) {
			for (Cookie cookie : cookies) {
				if (NAME.equals(cookie.getName()) && cookie.getValue() != null && !cookie.getValue().isEmpty()) {
					return cookie.getValue();
				}
			}
		}
		return null;
	}
}
