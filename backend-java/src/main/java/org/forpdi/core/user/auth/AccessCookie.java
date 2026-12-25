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
	private static final String SECURE_CONFIG = "session.cookie.secure";

	private AccessCookie() {
	}

	/**
	 * Sem a configuração session.cookie.secure, o cookie só exige HTTPS de quem acessa por HTTPS: exigir de todos
	 * impediria o login nas instalações sem ele.
	 */
	static boolean isSecure(HttpServletRequest request) {
		String configured = SystemConfigs.getConfig(SECURE_CONFIG, null);
		return configured == null ? request.isSecure() : !"false".equalsIgnoreCase(configured);
	}

	public static boolean isAlwaysSecure() {
		return "true".equalsIgnoreCase(SystemConfigs.getConfig(SECURE_CONFIG, null));
	}

	static void write(HttpServletRequest request, HttpServletResponse response, UserAccessToken token) {
		long seconds = (token.getExpiration().getTime() - System.currentTimeMillis()) / 1000;
		add(request, response, token.getRawToken(), Math.max(0, seconds));
	}

	static void clear(HttpServletRequest request, HttpServletResponse response) {
		add(request, response, "", 0);
	}

	/** O SameSite=Strict vem do undertow-handlers.conf: o Undertow ignora o atributo definido aqui. */
	private static void add(HttpServletRequest request, HttpServletResponse response, String value, long maxAge) {
		Cookie cookie = new Cookie(NAME, value);
		cookie.setPath(request.getContextPath() == null || request.getContextPath().isEmpty() ? "/" : request.getContextPath());
		cookie.setMaxAge((int) maxAge);
		cookie.setHttpOnly(true);
		cookie.setSecure(isSecure(request));
		response.addCookie(cookie); // o undertow-handlers.conf estragaria um cabeçalho montado à mão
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
