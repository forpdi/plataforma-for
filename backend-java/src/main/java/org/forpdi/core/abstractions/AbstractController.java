package org.forpdi.core.abstractions;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLEncoder;

import jakarta.inject.Inject;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.hibernate.PropertyValueException;
import org.forpdi.core.tenancy.Transactions;
import org.forpdi.core.user.auth.UserSession;

/**
 * Especialização da classe abstrata para controladores com o objetivo de fornecer um prefixo
 * para os end points REST e injetar o objeto de sessão de usuário automaticamente nos
 * controladores do sistema. Todos os controladores devem estender dessa classe.
 * 
 * @author Renato R. R. de Oliveira <renatorro@comp.ufla.br>
 *
 */
public abstract class AbstractController extends br.com.caelum.vraptor.boilerplate.AbstractController {

	/** Prefixo dos end points REST. */
	protected static final String BASEPATH = "/api";
	
	/** Objecto da sessão do usuário. Injetado automaticamente. */
	@Inject protected UserSession userSession;
	
	@Inject protected HttpServletResponse httpResponse;

	/** Use para gravações que precisam valer todas ou nenhuma. */
	@Inject protected Transactions transactions;

	/**
	 * Envia um PDF para ser aberto no navegador.
	 *
	 * @param title
	 *            nome sugerido para o arquivo, que pode vir do usuário
	 */
	protected void sendPdf(InputStream content, String title) throws IOException {
		String name = (title == null ? "" : title.replaceAll("\\p{Cntrl}", "").trim());
		name = URLEncoder.encode((name.isEmpty() ? "documento" : name) + ".pdf", "UTF-8").replace("+", "%20");
		// Sem reset(), que descartaria os cabeçalhos de segurança já definidos.
		this.httpResponse.setContentType("application/pdf");
		// Alguns navegadores aplicam a política de conteúdo ao próprio leitor de PDF, que ficaria em branco.
		this.httpResponse.setHeader("Content-Security-Policy", "frame-ancestors 'none'");
		this.httpResponse.setHeader("Content-Disposition", "inline; filename*=UTF-8''" + name);
		try (OutputStream out = this.httpResponse.getOutputStream()) {
			IOUtils.copy(content, out);
		}
		this.result.nothing();
	}

	/**
	 * Responde a um erro sem revelar detalhes internos. Registre a exceção no log antes.
	 */
	protected void fail(Throwable error) {
		if (error instanceof BusinessRuleException) {
			this.fail(error.getMessage());
		} else if (ExceptionUtils.indexOfType(error, PropertyValueException.class) >= 0) {
			this.fail("Há um campo obrigatório em branco. Preencha todos e tente de novo.");
		} else {
			this.fail("Ocorreu um erro inesperado. Tente novamente mais tarde.");
		}
	}
}
