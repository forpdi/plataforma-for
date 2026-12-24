package org.forpdi.core.tenancy;

import org.hibernate.SessionFactory;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.event.service.spi.EventListenerRegistry;
import org.hibernate.event.spi.EventType;
import org.hibernate.event.spi.PreDeleteEvent;
import org.hibernate.event.spi.PreDeleteEventListener;
import org.hibernate.event.spi.PreInsertEvent;
import org.hibernate.event.spi.PreInsertEventListener;
import org.hibernate.event.spi.PreUpdateEvent;
import org.hibernate.event.spi.PreUpdateEventListener;

/**
 * Confere a instituição de cada registro no momento da gravação. Alcança também os que
 * são gravados por cascata, que não passam pelos métodos do {@link TenantAwareDAO}.
 */
public class TenantWriteListener implements PreInsertEventListener, PreUpdateEventListener, PreDeleteEventListener {
	private static final long serialVersionUID = 1L;

	public static void register(SessionFactory factory) {
		EventListenerRegistry registry = ((SessionFactoryImplementor) factory).getServiceRegistry()
				.getService(EventListenerRegistry.class);
		TenantWriteListener listener = new TenantWriteListener();
		registry.appendListeners(EventType.PRE_INSERT, listener);
		registry.appendListeners(EventType.PRE_UPDATE, listener);
		registry.appendListeners(EventType.PRE_DELETE, listener);
	}

	@Override
	public boolean onPreInsert(PreInsertEvent event) {
		TenantAwareDAO dao = TenantAwareDAO.current();
		if (dao != null && dao.uses(event.getSession())) {
			dao.checkInsert(event.getSession(), event.getEntity());
		}
		return false;
	}

	@Override
	public boolean onPreUpdate(PreUpdateEvent event) {
		TenantAwareDAO dao = TenantAwareDAO.current();
		if (dao != null && dao.uses(event.getSession())) {
			dao.checkChange(event.getSession(), event.getEntity());
		}
		return false;
	}

	@Override
	public boolean onPreDelete(PreDeleteEvent event) {
		TenantAwareDAO dao = TenantAwareDAO.current();
		if (dao != null && dao.uses(event.getSession())) {
			dao.checkChange(event.getSession(), event.getEntity());
		}
		return false;
	}
}
