package org.forpdi.system;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.FilterConfig;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.jboss.logging.Logger;

/** Recusa alterações disparadas por páginas de outros sites (CSRF). */
public class SecurityFilter implements Filter {

	private static final Logger LOG = Logger.getLogger(SecurityFilter.class);
	private static final Set<String> SAFE_METHODS = new HashSet<String>(Arrays.asList("GET", "HEAD", "OPTIONS", "TRACE"));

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
		if (!isAllowed(request)) {
			LOG.warnf("Requisição de outro site recusada: %s %s", request.getMethod(), request.getRequestURI());
			response.sendError(HttpServletResponse.SC_FORBIDDEN);
			return;
		}
		chain.doFilter(request, response);
	}

	/**
	 * Os navegadores informam a origem em toda requisição que altera dados. Quando
	 * nenhum destes cabeçalhos existe, o cliente não é um navegador e não carrega o
	 * cookie de outra pessoa.
	 */
	static boolean isAllowed(HttpServletRequest request) {
		if (SAFE_METHODS.contains(request.getMethod())) {
			return true;
		}
		String site = request.getHeader("Sec-Fetch-Site");
		if (site != null) {
			return "same-origin".equals(site) || "none".equals(site);
		}
		String source = request.getHeader("Origin");
		if (source == null) {
			source = request.getHeader("Referer");
		}
		return source == null || isSameHost(source, request.getHeader("Host"));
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
}
