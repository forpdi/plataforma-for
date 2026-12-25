package org.forpdi.system;

import java.io.File;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Duration;

import org.apache.commons.mail.Email;
import org.apache.commons.mail.EmailAttachment;
import org.apache.commons.mail.EmailException;
import org.apache.commons.mail.HtmlEmail;
import org.apache.commons.mail.SimpleEmail;
import org.forpdi.core.properties.SystemConfigs;


public class EmailUtilsPlugin {

	/** A senha de exemplo do docker.dev.properties. Sem outra definida, o envio é sem autenticação. */
	private static final String EXAMPLE_PASSWORD = "forpdiforpdiforpdi";
	
	/**
	 * Envia um e-mail de texto simples.
	 */
	public static String sendSimpleEmail(String toEmail, String toName, String subject, String msg) throws EmailException {
		return compose(new SimpleEmail(), toEmail, toName, subject, msg).send();
	}

	static <T extends Email> T compose(T email, String toEmail, String toName, String subject, String msg)
			throws EmailException {
		configure(email);
		email.addTo(toEmail, toName);
		email.setSubject(singleLine(subject));
		email.setMsg(msg);
		return email;
	}

	/**
	 * Aplica as configurações de SMTP. Com SSL ou TLS, a conexão cifrada e a identidade do servidor são obrigatórias, menos
	 * na própria rede: ali é comum o certificado ter outro nome, e as versões anteriores não conferiam.
	 */
	static <T extends Email> T configure(T email) throws EmailException {
		String user = SystemConfigs.getConfig("smtp.user", null);
		String password = SystemConfigs.getConfig("smtp.password", "");
		if (user != null && !EXAMPLE_PASSWORD.equals(password)) {
			email.setAuthentication(user, password);
		}
		boolean ssl = "true".equals(SystemConfigs.getConfig("smtp.ssl"));
		boolean tls = "true".equals(SystemConfigs.getConfig("smtp.tls"));
		email.setCharset("UTF-8");
		email.setSocketConnectionTimeout(Duration.ofSeconds(10));
		email.setFrom(SystemConfigs.getConfig("smtp.from.email"), SystemConfigs.getConfig("smtp.from.name"));
		email.setHostName(SystemConfigs.getConfig("smtp.host"));
		email.setSmtpPort(Integer.parseInt(SystemConfigs.getConfig("smtp.port")));
		email.setSslSmtpPort(SystemConfigs.getConfig("smtp.port"));
		email.setSSLOnConnect(ssl);
		email.setStartTLSEnabled(tls);
		boolean internal = isInternal(SystemConfigs.getConfig("smtp.host"));
		email.setStartTLSRequired(tls && !ssl && !internal);
		email.setSSLCheckServerIdentity((ssl || tls) && !internal);
		return email;
	}
	
	/**
	 * Envia um e-mail em HTML.
	 *
	 * @param attachment     arquivo já localizado pela aplicação, ou null
	 * @param attachmentName nome exibido para o anexo
	 */
	public static String sendHtmlEmail(String toEmail, String toName, String subject, String msg, File attachment,
			String attachmentName) throws EmailException {
		HtmlEmail email = compose(new HtmlEmail(), toEmail, toName, subject, msg);
		if (attachment != null) {
			EmailAttachment part = new EmailAttachment();
			part.setPath(attachment.getPath());
			part.setDisposition(EmailAttachment.ATTACHMENT);
			part.setDescription(attachmentName);
			part.setName(attachmentName);
			email.attach(part);
		}
		return email.send();
	}

	static boolean isInternal(String host) {
		try {
			InetAddress address = InetAddress.getByName(host);
			return address.isLoopbackAddress() || address.isSiteLocalAddress();
		} catch (UnknownHostException ex) {
			return false;
		}
	}

	/** Uma quebra de linha no assunto acrescentaria cabeçalhos ao e-mail. */
	static String singleLine(String text) {
		return text == null ? "" : text.replaceAll("[\\r\\n]+", " ").trim();
	}
}
