package org.forpdi.core.jobs;

/** Dá aos testes de outros pacotes acesso à chave das tarefas internas. */
public final class InternalTaskKeyDeTeste {

	private InternalTaskKeyDeTeste() {
	}

	public static String valor() {
		return InternalTaskKey.value();
	}
}
