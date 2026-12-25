package org.forpdi.core.jobs;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

import jakarta.enterprise.context.ApplicationScoped;

import org.apache.commons.mail.EmailException;
import org.forpdi.system.EmailUtilsPlugin;
import org.jboss.logging.Logger;

import br.com.caelum.vraptor.tasks.Task;
import br.com.caelum.vraptor.tasks.scheduler.Scheduled;

/**
 * Tarefa que é executada a cada minuto, para verificar se existe algum e-mail
 * pendente para ser enviado.
 * 
 * @author Pedro Mutter
 *
 * 
 */
@ApplicationScoped
@Scheduled(fixedRate = 60000)
public class EmailSenderTask implements Task {

	public static Logger LOG = Logger.getLogger(EmailSenderTask.class);
	private Queue<NotificationEmail> queue;

	public EmailSenderTask() {
		this.queue = new ConcurrentLinkedQueue<>();
	}

	/**
	 * Retorna a fila de e-mails pendentes à ser enviados.
	 * 
	 * @return queue, fila de e-mails.
	 */
	public Queue<NotificationEmail> getQueue() {
		return queue;
	}

	/**
	 * Adiciona um e-mail à fila, para ser enviado na próxima vez que a tarefa
	 * for executada.
	 * 
	 * @param email
	 */
	public void add(NotificationEmail email) {
		queue.add(email);
	}

	/** Envia sem passar pela fila, para quem precisa saber se o envio deu certo. */
	public void sendNow(NotificationEmail email) throws EmailException {
		EmailUtilsPlugin.sendHtmlEmail(email.getEmail(), email.getName(), email.getSubject(), email.getBody(),
				email.getAttachment(), email.getAttachmentName());
	}

	/**
	 * Método que é executado a cada minuto, verificando se existe e-mail na
	 * fila e os enviando.
	 */
	@Override
	public void execute() {
		LOG.infof("Executando envio de %d emails...", this.queue.size());
		for (NotificationEmail email = this.queue.poll(); email != null; email = this.queue.poll()) {
			try {
				this.sendNow(email);
			} catch (EmailException | RuntimeException e) {
				LOG.error("Falha ao enviar e-mail.", e);
			}
		}
	}

}
