package org.forpdi.system;

import org.junit.Test;
import org.mockito.Mockito;

import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.SessionCookieConfig;

public class SessionCookieListenerTest {

	@Test
	public void cookieDeSessaoNaoEhLidoPorScriptsNemEnviadoPorOutrosSites() {
		ServletContext context = Mockito.mock(ServletContext.class);
		SessionCookieConfig cookie = Mockito.mock(SessionCookieConfig.class);
		Mockito.when(context.getSessionCookieConfig()).thenReturn(cookie);
		new SessionCookieListener().contextInitialized(new ServletContextEvent(context));
		Mockito.verify(cookie).setHttpOnly(true);
		Mockito.verify(cookie).setSecure(true);
		Mockito.verify(cookie).setAttribute("SameSite", "Lax");
	}
}
