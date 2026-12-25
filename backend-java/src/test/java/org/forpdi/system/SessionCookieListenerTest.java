package org.forpdi.system;

import static org.junit.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;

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
		Mockito.verify(cookie).setSecure(false); // o undertow-handlers.conf cuida de quem acessa por HTTPS
		Mockito.verify(cookie).setAttribute("SameSite", "Lax");
	}

	/** Sem estas regras, o cookie de acesso perde o SameSite e o de sessão trafega sem HTTPS. */
	@Test
	public void oUndertowCompletaAProtecaoDosCookies() throws Exception {
		List<String> regras = Files.readAllLines(Paths.get("src/main/webapp/WEB-INF/undertow-handlers.conf"));
		assertTrue(regras.contains("secure-cookie"));
		assertTrue(regras.contains("samesite-cookie(mode=Strict, cookie-pattern=plataforma_for_acesso, enable-client-checker=false)"));
	}
}
