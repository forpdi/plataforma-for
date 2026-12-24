package org.forpdi.core.abstractions;

/**
 * Operação recusada por uma regra do sistema. A mensagem é escrita para o usuário e pode
 * ser exibida na tela, ao contrário das mensagens das demais exceções.
 */
public class BusinessRuleException extends IllegalArgumentException {
	private static final long serialVersionUID = 1L;

	public BusinessRuleException(String message) {
		super(message);
	}
}
