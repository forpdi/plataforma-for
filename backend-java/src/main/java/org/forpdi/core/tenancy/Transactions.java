package org.forpdi.core.tenancy;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;

/**
 * Reúne várias gravações em uma única transação. Fora daqui, cada chamada a
 * persist, save, update ou delete é uma transação própria, e um erro no meio de uma
 * operação deixa os dados pela metade.
 */
@RequestScoped
public class Transactions {

	/** Gravações que valem todas ou nenhuma. */
	public interface Operation {
		void run() throws Exception;
	}

	@Inject private TenantAwareDAO dao;

	/** Executa a operação e desfaz tudo o que ela gravou se houver uma exceção. */
	public void run(Operation operation) {
		this.dao.join(() -> {
			try {
				operation.run();
			} catch (RuntimeException ex) {
				throw ex;
			} catch (Exception ex) {
				throw new IllegalStateException(ex.getMessage(), ex);
			}
		});
	}
}
