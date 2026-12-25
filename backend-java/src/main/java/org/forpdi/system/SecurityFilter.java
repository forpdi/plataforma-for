package org.forpdi.system;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;

import org.jboss.logging.Logger;

/**
 * Proteções comuns a todas as requisições:
 * <ul>
 * <li>recusa tudo enquanto os dados de uma versão anterior são convertidos;</li>
 * <li>recusa alterações disparadas por páginas de outros sites (CSRF);</li>
 * <li>envia os cabeçalhos de segurança;</li>
 * <li>descarta os cabeçalhos de CORS que a biblioteca base envia liberando
 * qualquer origem: a interface é servida no mesmo endereço da API;</li>
 * <li>impede que um valor quebre os cabeçalhos da resposta.</li>
 * </ul>
 */
public class SecurityFilter implements Filter {

	/** Atributo do contexto que existe enquanto os dados de uma versão anterior são convertidos. */
	public static final String UPDATING = "forpdi.updating";

	private static final Logger LOG = Logger.getLogger(SecurityFilter.class);
	private static final Set<String> SAFE_METHODS = new HashSet<String>(Arrays.asList("GET", "HEAD", "OPTIONS", "TRACE"));
	private static final Set<String> BODY_TYPES = new HashSet<>(Arrays.asList("application/json", "json",
			"multipart/form-data", "application/x-www-form-urlencoded"));

	private static final int MAX_HEADER = 4096;
	private static final int MAX_PAGE = 1000000;
	/** A interface pede no máximo 500 itens por página. */
	private static final int MAX_PAGE_SIZE = 500;

	@Override
	public void init(FilterConfig config) {
	}

	@Override
	public void destroy() {
	}

	@Override
	public void doFilter(ServletRequest servletRequest, ServletResponse servletResponse, FilterChain chain)
			throws IOException, ServletException {
		HttpServletRequest request = (HttpServletRequest) servletRequest;
		HttpServletResponse response = (HttpServletResponse) servletResponse;
		response.setHeader("X-Content-Type-Options", "nosniff");
		response.setHeader("X-Frame-Options", "DENY");
		response.setHeader("Referrer-Policy", "same-origin");
		response.setHeader("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'");
		response.setHeader("Cache-Control", "no-store");
		if (request.getServletContext().getAttribute(UPDATING) != null) {
			response.setHeader("Retry-After", "30");
			response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE,
					"O sistema está sendo atualizado. Tente de novo em alguns minutos.");
			return;
		}
		if (request.getCharacterEncoding() == null) {
			// Precisa ser definida antes da primeira leitura de parâmetros, feita logo abaixo.
			request.setCharacterEncoding("UTF-8");
		}
		if (request.getParameter("_method") != null) {
			// O VRaptor trocaria o método da requisição depois das conferências deste filtro.
			response.sendError(HttpServletResponse.SC_BAD_REQUEST);
			return;
		}
		if (!isAllowed(request)) {
			LOG.warnf("Requisição de outro site recusada: %s %s", request.getMethod(), request.getRequestURI());
			response.sendError(HttpServletResponse.SC_FORBIDDEN);
			return;
		}
		if (!hasSupportedBody(request)) {
			response.sendError(HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE);
			return;
		}
		if (!hasValidPagination(request)) {
			response.sendError(HttpServletResponse.SC_BAD_REQUEST);
			return;
		}
		chain.doFilter(request, new SafeResponse(response));
	}

	/** O VRaptor continuaria a execução mesmo sem conseguir ler o corpo da requisição. */
	static boolean hasSupportedBody(HttpServletRequest request) {
		String type = request.getContentType();
		return SAFE_METHODS.contains(request.getMethod()) || type == null || type.isEmpty()
				|| BODY_TYPES.contains(type.split(";")[0].trim().toLowerCase(Locale.ROOT));
	}

	/** Recusa páginas negativas ou grandes demais, que consumiriam a memória do servidor. */
	static boolean hasValidPagination(HttpServletRequest request) {
		if (!"GET".equals(request.getMethod())) {
			return true;
		}
		return isBetween(request.getParameter("page"), MAX_PAGE)
				&& isBetween(request.getParameter("pageSize"), MAX_PAGE_SIZE)
				&& isBetween(request.getParameter("limit"), MAX_PAGE_SIZE);
	}

	private static boolean isBetween(String value, int max) {
		if (value == null || value.isEmpty() || "null".equals(value) || "undefined".equals(value)) {
			return true;
		}
		return value.matches("\\d{1,7}") && Integer.parseInt(value) <= max;
	}

	/**
	 * A API só atende às páginas do próprio endereço. Os navegadores informam a origem
	 * em toda requisição que altera dados. Quando
	 * nenhum destes cabeçalhos existe, o cliente não é um navegador e não carrega o
	 * cookie de outra pessoa.
	 */
	static boolean isAllowed(HttpServletRequest request) {
		String site = request.getHeader("Sec-Fetch-Site");
		if (SAFE_METHODS.contains(request.getMethod())) {
			// Algumas consultas gravam dados, como a que marca as notificações como lidas.
			return !"cross-site".equals(site) || !isApi(request) || isFileNavigation(request);
		}
		if (site != null) {
			return "same-origin".equals(site) || "none".equals(site);
		}
		String source = request.getHeader("Origin");
		if (source == null) {
			source = request.getHeader("Referer");
		}
		return source == null || isSameHost(source, request.getHeader("Host"));
	}

	private static boolean isApi(HttpServletRequest request) {
		return String.valueOf(request.getRequestURI()).contains("/api/");
	}

	/** Abrir o link de um anexo recebido por e-mail continua funcionando. */
	private static boolean isFileNavigation(HttpServletRequest request) {
		return "navigate".equals(request.getHeader("Sec-Fetch-Mode")) && request.getRequestURI().matches(".*/api/file/\\d+");
	}

	private static boolean isSameHost(String source, String host) {
		try {
			String authority = new URI(source).getRawAuthority();
			return authority != null && host != null
					&& authority.toLowerCase(Locale.ROOT).equals(host.toLowerCase(Locale.ROOT));
		} catch (URISyntaxException ex) {
			return false;
		}
	}

	/**
	 * O Undertow deixa passar quebras de linha quando os cabeçalhos da resposta são muito grandes (CVE-2026-149713, ainda
	 * sem correção), e um valor escolhido por quem acessa poderia criar outros cabeçalhos.
	 */
	static String headerValue(String value) {
		String clean = value == null ? null : value.replaceAll("\\p{Cntrl}", " ");
		return clean == null || clean.length() <= MAX_HEADER ? clean : clean.substring(0, MAX_HEADER);
	}

	private static class SafeResponse extends HttpServletResponseWrapper {

		SafeResponse(HttpServletResponse response) {
			super(response);
		}

		/** A anotação NoCache deixaria o navegador guardar a resposta em disco: vale o no-store deste filtro. */
		private static boolean isBlocked(String name, String value) {
			return name.toLowerCase(Locale.ROOT).startsWith("access-control-") || "P3P".equalsIgnoreCase(name)
					|| "Cache-Control".equalsIgnoreCase(name) && value.contains("no-cache");
		}

		@Override
		public void setHeader(String name, String value) {
			if (!isBlocked(name, value)) {
				super.setHeader(name, headerValue(value));
			}
		}

		@Override
		public void addHeader(String name, String value) {
			if (!isBlocked(name, value)) {
				super.addHeader(name, headerValue(value));
			}
		}

		@Override
		public void sendRedirect(String location) throws IOException {
			super.sendRedirect(headerValue(location));
		}
	}
}
