package org.forpdi.core.tenancy;

import org.hibernate.SessionFactory;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.event.service.spi.EventListenerRegistry;
import org.hibernate.event.spi.EventType;
import org.hibernate.event.spi.PostLoadEvent;
import org.hibernate.event.spi.PostLoadEventListener;

/**
 * Última barreira contra consultas sem filtro de instituição: a requisição falha
 * se qualquer consulta carregar um registro alheio, em vez de devolvê-lo.
 */
public class TenantLoadListener implements PostLoadEventListener {
	private static final long serialVersionUID = 1L;

	public static void register(SessionFactory factory) {
		((SessionFactoryImplementor) factory).getServiceRegistry().getService(EventListenerRegistry.class)
				.appendListeners(EventType.POST_LOAD, new TenantLoadListener());
	}

	@Override
	public void onPostLoad(PostLoadEvent event) {
		TenantAwareDAO dao = TenantAwareDAO.current();
		if (dao != null) {
			dao.checkLoaded(event.getEntity());
		}
	}
}
