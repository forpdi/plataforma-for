package org.forpdi.system;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.Test;
import org.mockito.InOrder;
import org.mockito.Mockito;

public class SecurityFilterTest {

	private static HttpServletRequest requisicao(String metodo, String... cabecalhos) {
		HttpServletRequest request = Mockito.mock(HttpServletRequest.class);
		Mockito.when(request.getMethod()).thenReturn(metodo);
		Mockito.when(request.getHeader("Host")).thenReturn("for.edu.br:8081");
		ServletContext contexto = Mockito.mock(ServletContext.class);
		Mockito.when(request.getServletContext()).thenReturn(contexto);
		for (int i = 0; i < cabecalhos.length; i += 2) {
			Mockito.when(request.getHeader(cabecalhos[i])).thenReturn(cabecalhos[i + 1]);
		}
		return request;
	}

	private static void assertPermitida(boolean esperado, String metodo, String... cabecalhos) {
		assertEquals(metodo + " " + String.join(" ", cabecalhos), esperado,
				SecurityFilter.isAllowed(requisicao(metodo, cabecalhos)));
	}

	@Test
	public void alteracaoSoEhAceitaDoProprioSite() {
		assertPermitida(true, "POST", "Origin", "https://FOR.edu.br:8081");
		assertPermitida(true, "POST", "Referer", "https://for.edu.br:8081/#/home");
		assertPermitida(true, "DELETE", "Sec-Fetch-Site", "same-origin");
		assertPermitida(true, "POST");

		for (String metodo : new String[] { "POST", "PUT", "DELETE", "PATCH" }) {
			assertPermitida(false, metodo, "Origin", "https://outro.br");
			assertPermitida(false, metodo, "Origin", "null");
			assertPermitida(false, metodo, "Origin", "https://for.edu.br:8081.outro.br");
			assertPermitida(false, metodo, "Origin", "https://for.edu.br:8081@outro.br");
			assertPermitida(false, metodo, "Referer", "https://outro.br/?https://for.edu.br:8081");
			assertPermitida(false, metodo, "Sec-Fetch-Site", "cross-site");
			assertPermitida(false, metodo, "Sec-Fetch-Site", "same-site", "Origin", "https://for.edu.br:8081");
		}
	}

	@Test
	public void soAceitaCorposQueASApisUsam() {
		String[] aceitos = { null, "", "application/json", "Application/JSON; charset=UTF-8", "json",
				"multipart/form-data; boundary=x", "application/x-www-form-urlencoded" };
		for (String tipo : aceitos) {
			assertTrue(tipo, corpo("POST", tipo));
		}
		for (String tipo : new String[] { "application/xml", "text/xml", "text/plain", "application/jsonx" }) {
			assertFalse(tipo, corpo("PUT", tipo));
		}
		assertTrue(corpo("GET", "text/plain"));
	}

	private static boolean corpo(String metodo, String tipo) {
		HttpServletRequest request = requisicao(metodo);
		Mockito.when(request.getContentType()).thenReturn(tipo);
		return SecurityFilter.hasSupportedBody(request);
	}

	private static boolean leitura(String caminho, String... cabecalhos) {
		HttpServletRequest request = requisicao("GET", cabecalhos);
		Mockito.when(request.getRequestURI()).thenReturn("/plataforma-for" + caminho);
		return SecurityFilter.isAllowed(request);
	}

	@Test
	public void outroSiteNaoConsultaAApi() {
		String[] deOutroSite = { "Sec-Fetch-Site", "cross-site", "Sec-Fetch-Mode", "no-cors" };
		assertFalse(leitura("/api/notification/notifications", deOutroSite));
		assertFalse(leitura("/api/file/10", deOutroSite));
		assertTrue(leitura("/environment", deOutroSite));
		assertTrue(leitura("/api/notification/notifications", "Sec-Fetch-Site", "same-origin"));
		assertTrue(leitura("/api/notification/notifications"));
	}

	@Test
	public void linkParaAnexoContinuaFuncionando() {
		String[] navegacao = { "Sec-Fetch-Site", "cross-site", "Sec-Fetch-Mode", "navigate" };
		assertTrue(leitura("/api/file/10", navegacao));
		assertFalse(leitura("/api/risk/history", navegacao));
		assertFalse(leitura("/api/file/10/x", navegacao));
	}

	@Test
	public void enviaCabecalhosDeSegurancaEDescartaOsDeCors() throws Exception {
		HttpServletResponse response = Mockito.mock(HttpServletResponse.class);
		FilterChain aplicacao = (request, resposta) -> {
			((HttpServletResponse) resposta).setHeader("Access-Control-Allow-Origin", "*");
			((HttpServletResponse) resposta).addHeader("access-control-allow-credentials", "true");
			((HttpServletResponse) resposta).setHeader("X-Outro", "1");
			((HttpServletResponse) resposta).setHeader("Cache-Control", "private, no-cache, must-revalidate");
		};
		new SecurityFilter().doFilter(requisicao("GET"), response, aplicacao);
		Mockito.verify(response).setHeader("X-Content-Type-Options", "nosniff");
		Mockito.verify(response).setHeader("X-Frame-Options", "DENY");
		Mockito.verify(response).setHeader("X-Outro", "1");
		Mockito.verify(response).setHeader("Cache-Control", "no-store");
		Mockito.verify(response, Mockito.never()).setHeader("Cache-Control", "private, no-cache, must-revalidate");
		Mockito.verify(response, Mockito.never()).setHeader(Mockito.startsWith("Access-Control"), Mockito.any());
		Mockito.verify(response, Mockito.never()).addHeader(Mockito.startsWith("access-control"), Mockito.any());
	}

	@Test
	public void requisicaoRecusadaNaoChegaNaAplicacao() throws Exception {
		HttpServletResponse response = Mockito.mock(HttpServletResponse.class);
		FilterChain aplicacao = Mockito.mock(FilterChain.class);
		new SecurityFilter().doFilter(requisicao("POST", "Origin", "https://outro.br"), response, aplicacao);
		Mockito.verify(response).sendError(HttpServletResponse.SC_FORBIDDEN);
		Mockito.verifyNoInteractions(aplicacao);
	}

	@Test
	public void recusaTudoEnquantoOsDadosAntigosSaoConvertidos() throws Exception {
		for (String metodo : new String[] { "GET", "POST" }) {
			HttpServletRequest request = requisicao(metodo);
			Mockito.when(request.getServletContext().getAttribute(SecurityFilter.UPDATING)).thenReturn(true);
			HttpServletResponse response = Mockito.mock(HttpServletResponse.class);
			FilterChain aplicacao = Mockito.mock(FilterChain.class);
			new SecurityFilter().doFilter(request, response, aplicacao);
			Mockito.verify(response).sendError(Mockito.eq(HttpServletResponse.SC_SERVICE_UNAVAILABLE), Mockito.anyString());
			Mockito.verifyNoInteractions(aplicacao);
		}
	}

	@Test
	public void metodoNaoPodeSerTrocadoPorParametro() throws Exception {
		for (String metodo : new String[] { "HEAD", "POST", "OPTIONS" }) {
			HttpServletRequest request = requisicao(metodo, "Sec-Fetch-Site", "same-origin");
			Mockito.when(request.getParameter("_method")).thenReturn("DELETE");
			HttpServletResponse response = Mockito.mock(HttpServletResponse.class);
			FilterChain aplicacao = Mockito.mock(FilterChain.class);
			new SecurityFilter().doFilter(request, response, aplicacao);
			Mockito.verify(response).sendError(HttpServletResponse.SC_BAD_REQUEST);
			Mockito.verifyNoInteractions(aplicacao);
			InOrder ordem = Mockito.inOrder(request);
			ordem.verify(request).setCharacterEncoding("UTF-8");
			ordem.verify(request).getParameter("_method");
		}
	}

	@Test
	public void recusaPaginasForaDoLimite() throws Exception {
		String[][] casos = { { "pageSize", "500", "s" }, { "limit", "10", "s" }, { "page", "0", "s" }, { "page", "", "s" },
				{ "pageSize", "null", "s" }, { "pageSize", "501", "n" }, { "limit", "99999999999", "n" },
				{ "page", "-1", "n" }, { "pageSize", "abc", "n" } };
		for (String[] caso : casos) {
			HttpServletRequest request = requisicao("GET");
			Mockito.when(request.getParameter(caso[0])).thenReturn(caso[1]);
			assertEquals(caso[0] + "=" + caso[1], "s".equals(caso[2]), SecurityFilter.hasValidPagination(request));
		}
		HttpServletRequest request = requisicao("GET");
		Mockito.when(request.getParameter("pageSize")).thenReturn("100000");
		HttpServletResponse response = Mockito.mock(HttpServletResponse.class);
		new SecurityFilter().doFilter(request, response, Mockito.mock(FilterChain.class));
		Mockito.verify(response).sendError(HttpServletResponse.SC_BAD_REQUEST);
	}

	/** CVE-2026-149713: o Undertow não confere os valores quando os cabeçalhos da resposta são muito grandes. */
	@Test
	public void valorDeCabecalhoNaoCriaOutros() {
		assertEquals("a.pdf  Set-Cookie: x=1", SecurityFilter.headerValue("a.pdf\r\nSet-Cookie: x=1"));
		assertEquals(4096, SecurityFilter.headerValue("á".repeat(20000)).length());
		assertEquals("ação.pdf", SecurityFilter.headerValue("ação.pdf"));
	}
}
