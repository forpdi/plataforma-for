package org.forpdi.system;

import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.servlet.SessionCookieConfig;

import org.forpdi.core.user.auth.AccessCookie;

/** Protege o cookie de sessão dos scripts da página. O undertow-handlers.conf o restringe ao HTTPS de quem acessa por ele. */
public class SessionCookieListener implements ServletContextListener {

	@Override
	public void contextInitialized(ServletContextEvent event) {
		SessionCookieConfig cookie = event.getServletContext().getSessionCookieConfig();
		cookie.setHttpOnly(true);
		cookie.setSecure(AccessCookie.isAlwaysSecure());
		cookie.setAttribute("SameSite", "Lax");
	}

	@Override
	public void contextDestroyed(ServletContextEvent event) {
	}
}
