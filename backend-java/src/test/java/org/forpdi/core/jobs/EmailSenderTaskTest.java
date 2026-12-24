package org.forpdi.core.jobs;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

public class EmailSenderTaskTest {

	private static final int REQUISICOES = 4;
	private static final int POR_REQUISICAO = 5000;

	@Test
	public void envioSimultaneoNaoPerdeNemRepeteEmails() throws Exception {
		EmailSenderTask fila = new EmailSenderTask();
		List<Thread> requisicoes = new ArrayList<>();
		for (int i = 0; i < REQUISICOES; i++) {
			Thread requisicao = new Thread(() -> {
				for (int j = 0; j < POR_REQUISICAO; j++) {
					fila.add(new NotificationEmail("a@a.edu.br", "A", "Assunto", "Corpo"));
				}
			});
			requisicoes.add(requisicao);
			requisicao.start();
		}
		int retirados = 0;
		while (retirados < REQUISICOES * POR_REQUISICAO && vivas(requisicoes, fila)) {
			retirados += fila.getQueue().poll() == null ? 0 : 1;
		}
		assertEquals(REQUISICOES * POR_REQUISICAO, retirados);
		assertEquals(0, fila.getQueue().size());
	}

	private static boolean vivas(List<Thread> requisicoes, EmailSenderTask fila) {
		return !fila.getQueue().isEmpty() || requisicoes.stream().anyMatch(Thread::isAlive) || !fila.getQueue().isEmpty();
	}
}
