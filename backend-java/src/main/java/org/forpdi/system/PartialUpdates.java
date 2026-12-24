package org.forpdi.system;

import org.hibernate.boot.Metadata;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.integrator.spi.Integrator;
import org.hibernate.service.spi.SessionFactoryServiceRegistry;

/**
 * Faz cada gravação alterar só as colunas que mudaram. Sem isso, o Hibernate regrava a linha inteira,
 * e quem edita um registro desfaz o que outra pessoa mudou nele desde a leitura, inclusive a exclusão.
 */
public class PartialUpdates implements Integrator {

	@Override
	public void integrate(Metadata metadata, SessionFactoryImplementor factory, SessionFactoryServiceRegistry registry) {
		metadata.getEntityBindings().forEach(entity -> entity.setDynamicUpdate(true));
	}

	@Override
	public void disintegrate(SessionFactoryImplementor factory, SessionFactoryServiceRegistry registry) {
	}
}
