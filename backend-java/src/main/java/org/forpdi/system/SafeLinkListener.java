package org.forpdi.system;

import org.forpdi.core.abstractions.BusinessRuleException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import org.hibernate.SessionFactory;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.event.service.spi.EventListenerRegistry;
import org.hibernate.event.spi.EventType;
import org.hibernate.event.spi.PreInsertEvent;
import org.hibernate.event.spi.PreInsertEventListener;
import org.hibernate.event.spi.PreUpdateEvent;
import org.hibernate.event.spi.PreUpdateEventListener;

/**
 * Impede gravar endereços que os navegadores executariam ao clicar, como os
 * iniciados por javascript:. Vale para qualquer origem dos dados, inclusive a
 * restauração de backup.
 */
public class SafeLinkListener implements PreInsertEventListener, PreUpdateEventListener {
	private static final long serialVersionUID = 1L;

	/** Campos exibidos como link na interface. */
	private static final Set<String> LINKS = new HashSet<String>(Arrays.asList("fileLink", "linkFPDI", "url"));

	public static void register(SessionFactory factory) {
		EventListenerRegistry registry = ((SessionFactoryImplementor) factory).getServiceRegistry()
				.getService(EventListenerRegistry.class);
		SafeLinkListener listener = new SafeLinkListener();
		registry.appendListeners(EventType.PRE_INSERT, listener);
		registry.appendListeners(EventType.PRE_UPDATE, listener);
	}

	@Override
	public boolean onPreInsert(PreInsertEvent event) {
		check(event.getPersister().getPropertyNames(), event.getState(), null);
		return false;
	}

	@Override
	public boolean onPreUpdate(PreUpdateEvent event) {
		check(event.getPersister().getPropertyNames(), event.getState(), event.getOldState());
		return false;
	}

	/** Um valor antigo que não mudou é aceito, para que o registro ainda possa ser excluído. */
	private static void check(String[] names, Object[] state, Object[] oldState) {
		for (int i = 0; i < names.length; i++) {
			if (LINKS.contains(names[i]) && state[i] instanceof String && !isSafe((String) state[i])
					&& (oldState == null || !state[i].equals(oldState[i]))) {
				throw new BusinessRuleException("O endereço do link não é válido.");
			}
		}
	}

	/** Aceita caminhos relativos e os esquemas http e https. */
	public static boolean isSafe(String link) {
		// Os navegadores ignoram espaços e caracteres de controle no esquema.
		String normalized = link.replaceAll("[\\p{Cntrl}\\s]", "").toLowerCase(Locale.ROOT);
		int colon = normalized.indexOf(':');
		if (colon < 0 || normalized.substring(0, colon).matches(".*[/?#].*")) {
			return true;
		}
		String scheme = normalized.substring(0, colon);
		return "http".equals(scheme) || "https".equals(scheme);
	}
}
