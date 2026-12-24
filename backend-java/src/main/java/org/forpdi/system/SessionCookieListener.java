package org.forpdi.system;

import javax.servlet.ServletContextEvent;
import javax.servlet.ServletContextListener;
import javax.servlet.SessionCookieConfig;

import org.forpdi.core.user.auth.AccessCookie;

/** Protege o cookie de sessão: os scripts da página não o leem e ele só trafega por HTTPS. */
public class SessionCookieListener implements ServletContextListener {

	@Override
	public void contextInitialized(ServletContextEvent event) {
		SessionCookieConfig cookie = event.getServletContext().getSessionCookieConfig();
		cookie.setHttpOnly(true);
		cookie.setSecure(AccessCookie.isSecure());
	}

	@Override
	public void contextDestroyed(ServletContextEvent event) {
	}
}
