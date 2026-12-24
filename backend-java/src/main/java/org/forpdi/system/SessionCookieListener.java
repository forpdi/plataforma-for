package org.forpdi.system;

import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.servlet.SessionCookieConfig;

import org.forpdi.core.user.auth.AccessCookie;

/** Protege o cookie de sessão: os scripts da página não o leem e ele só trafega por HTTPS. */
public class SessionCookieListener implements ServletContextListener {

	@Override
	public void contextInitialized(ServletContextEvent event) {
		SessionCookieConfig cookie = event.getServletContext().getSessionCookieConfig();
		cookie.setHttpOnly(true);
		cookie.setSecure(AccessCookie.isSecure());
		cookie.setAttribute("SameSite", "Lax");
	}

	@Override
	public void contextDestroyed(ServletContextEvent event) {
	}
}
