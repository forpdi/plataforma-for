package org.forpdi.system;

import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.apache.commons.mail.Email;
import org.apache.commons.mail.EmailAttachment;
import org.apache.commons.mail.EmailException;
import org.apache.commons.mail.HtmlEmail;
import org.apache.commons.mail.SimpleEmail;
import org.forpdi.core.properties.SystemConfigs;
import org.jboss.logging.Logger;


public class EmailUtilsPlugin {

	/** A senha de exemplo do docker.dev.properties. Sem outra definida, o envio é sem autenticação. */
	private static final String EXAMPLE_PASSWORD = "forpdiforpdiforpdi";
	private static final Logger LOG = Logger.getLogger(EmailUtilsPlugin.class);
	/** Servidores da própria rede que já enviaram com conexão cifrada desde que o sistema iniciou. */
	private static final Set<String> ENCRYPTED = ConcurrentHashMap.newKeySet();
	
	/**
	 * Envia um e-mail de texto simples.
	 */
	public static String sendSimpleEmail(String toEmail, String toName, String subject, String msg) throws EmailException {
		return send(() -> compose(new SimpleEmail(), toEmail, toName, subject, msg));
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
		return send(() -> {
			HtmlEmail email = compose(new HtmlEmail(), toEmail, toName, subject, msg);
			if (attachment != null) {
				EmailAttachment part = new EmailAttachment();
				part.setPath(attachment.getPath());
				part.setDisposition(EmailAttachment.ATTACHMENT);
				part.setDescription(attachmentName);
				part.setName(attachmentName);
				email.attach(part);
			}
			return email;
		});
	}

	/** Monta a mensagem. Cada tentativa de envio precisa de uma nova. */
	@FunctionalInterface
	interface Message {
		Email compose() throws EmailException;
	}

	/**
	 * Um servidor da própria rede pode não oferecer a conexão cifrada, e as versões anteriores enviavam assim mesmo. Isso
	 * só vale para o que nunca a ofereceu: se um que já a usou deixar de oferecer, alguém pode estar no meio do caminho.
	 */
	static String send(Message message) throws EmailException {
		Email email = message.compose();
		if (!email.isStartTLSEnabled() || email.isStartTLSRequired() || email.isSSLOnConnect()) {
			return email.send();
		}
		String server = email.getHostName() + ":" + email.getSmtpPort();
		email.setStartTLSRequired(true);
		try {
			String id = email.send();
			remember(server);
			return id;
		} catch (EmailException ex) {
			if (!isWithoutEncryption(ex)) {
				throw ex;
			}
			if (hasUsedEncryption(server)) {
				throw new EmailException("O servidor de e-mail " + server + " deixou de oferecer a conexão cifrada, e nada foi enviado."
						+ " Se a mudança for esperada, use SMTP_TLS=false.", ex);
			}
		}
		LOG.warnf("O servidor de e-mail %s não oferece a conexão cifrada pedida em SMTP_TLS. O envio será feito sem ela.", server);
		return message.compose().send();
	}

	private static boolean isWithoutEncryption(Throwable error) {
		for (Throwable cause = error; cause != null; cause = cause.getCause()) {
			if (String.valueOf(cause.getMessage()).contains("STARTTLS is required")) {
				return true;
			}
		}
		return false;
	}

	/** Fica junto dos anexos, para valer também depois de reiniciar. */
	private static Path encryptedServers() {
		String folder = SystemConfigs.getConfig("store.files", null);
		return folder == null ? null : Path.of(folder, ".smtp-cifrado");
	}

	private static boolean hasUsedEncryption(String server) throws EmailException {
		try {
			return ENCRYPTED.contains(server) || isListed(server);
		} catch (IOException ex) {
			throw new EmailException("Não foi possível ler " + encryptedServers() + ", com os servidores de e-mail que usam conexão"
					+ " cifrada. Nada foi enviado. Corrija a permissão do arquivo.", ex);
		}
	}

	private static boolean isListed(String server) throws IOException {
		Path list = encryptedServers();
		return list != null && Files.exists(list) && Files.readAllLines(list).contains(server);
	}

	/** O e-mail já foi enviado: um erro aqui não pode parecer uma falha no envio. O próximo envio tenta anotar de novo. */
	private static void remember(String server) {
		Path list = encryptedServers();
		ENCRYPTED.add(server);
		try {
			if (list != null && !isListed(server)) {
				Files.createDirectories(list.getParent());
				Files.writeString(list, server + System.lineSeparator(), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
			}
		} catch (IOException ex) {
			LOG.error("Não foi possível anotar que o servidor de e-mail usa conexão cifrada.", ex);
		}
	}

	/** Visível para os testes: como se o sistema tivesse reiniciado. */
	static void forget() {
		ENCRYPTED.clear();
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
