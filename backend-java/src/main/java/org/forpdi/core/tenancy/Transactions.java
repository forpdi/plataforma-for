package org.forpdi.core.tenancy;

import java.io.Serializable;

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

	/**
	 * Como {@link #run(Operation)}, mas antes espera terminar outra alteração do mesmo registro. Use
	 * quando a operação troca os filhos dele: duas ao mesmo tempo deixariam os filhos das duas.
	 */
	public void runExclusively(Serializable record, Operation operation) {
		this.run(() -> {
			this.dao.lock(record);
			operation.run();
		});
	}

	/**
	 * Para um registro que faz parte de outro, como o item de uma política: bloqueia primeiro o
	 * conjunto, para que ele não seja excluído nem alterado enquanto isso. Sempre nesta ordem, ou duas
	 * operações esperariam uma pela outra.
	 */
	public void runExclusively(Serializable root, Serializable record, Operation operation) {
		if (root == null) {
			this.runExclusively(record, operation);
			return;
		}
		this.run(() -> {
			this.dao.lock(root);
			this.dao.lock(record);
			operation.run();
		});
	}

	/**
	 * Dentro de uma operação, impede que outra pessoa exclua ou altere este registro até o fim dela.
	 * Recusa um registro que já foi excluído.
	 */
	public void hold(Serializable record) {
		this.dao.lock(record);
	}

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
