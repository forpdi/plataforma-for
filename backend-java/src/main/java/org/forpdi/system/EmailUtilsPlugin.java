package org.forpdi.system;

import org.apache.commons.mail.Email;
import org.apache.commons.mail.EmailAttachment;
import org.apache.commons.mail.EmailException;
import org.apache.commons.mail.HtmlEmail;
import org.apache.commons.mail.SimpleEmail;
import org.forpdi.core.properties.SystemConfigs;


public class EmailUtilsPlugin {
	
	/**
	 * Envia email de notificações
	 * @param toEmail
	 * 			Email
	 * @param toName
	 * 			Nome
	 * @param subject
	 * 			Assunto
	 * @param msg
	 * 		Mensagem
	 * @return
	 * @throws EmailException
	 */
	/**
	 * Envia um e-mail de texto simples.
	 */
	public static String sendSimpleEmail(String toEmail, String toName, String subject, String msg) throws EmailException {
		Email email = configure(new SimpleEmail());
		email.addTo(toEmail, toName);
		email.setSubject(subject);
		email.setMsg(msg);
		return email.send();
	}

	/** Aplica as configurações de SMTP. Com SSL ou TLS, a conexão cifrada e a identidade do servidor são obrigatórias. */
	static <T extends Email> T configure(T email) throws EmailException {
		String user = SystemConfigs.getConfig("smtp.user", null);
		if (user != null) {
			email.setAuthentication(user, SystemConfigs.getConfig("smtp.password", ""));
		}
		boolean ssl = "true".equals(SystemConfigs.getConfig("smtp.ssl"));
		boolean tls = "true".equals(SystemConfigs.getConfig("smtp.tls"));
		email.setCharset("UTF-8");
		email.setFrom(SystemConfigs.getConfig("smtp.from.email"), SystemConfigs.getConfig("smtp.from.name"));
		email.setHostName(SystemConfigs.getConfig("smtp.host"));
		email.setSmtpPort(Integer.parseInt(SystemConfigs.getConfig("smtp.port")));
		email.setSslSmtpPort(SystemConfigs.getConfig("smtp.port"));
		email.setSSLOnConnect(ssl);
		email.setStartTLSEnabled(tls);
		email.setStartTLSRequired(tls && !ssl);
		email.setSSLCheckServerIdentity(ssl || tls);
		return email;
	}
	
	/**
	 * Eviar email com imagens e outros contéudos
	 * @param toEmail
	 * 			Email
	 * @param toName
	 * 			Nome
	 * @param subject
	 * 			Assunto
	 * @param msg
	 * 			Mensagem
	 * @return
	 * @throws EmailException
	 */
	public static String sendHtmlEmail(String toEmail, String toName, String subject, String msg, String attach) throws EmailException {
		HtmlEmail email = configure(new HtmlEmail());
		email.addTo(toEmail, toName);
		email.setSubject(subject);
		email.setMsg(msg);

		// Create the attachment
		if(attach !=null) {
			EmailAttachment attachment = new EmailAttachment();
			attachment.setPath(SystemConfigs.getConfig("store.files")+attach);
			attachment.setDisposition(EmailAttachment.ATTACHMENT);
			attachment.setDescription(attach);
			attachment.setName(attach);
			email.attach(attachment);
		}
		
		return email.send();
	}
}
