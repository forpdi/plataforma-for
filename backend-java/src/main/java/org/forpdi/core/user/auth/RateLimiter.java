package org.forpdi.core.user.auth;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.enterprise.context.ApplicationScoped;

/**
 * Limita tentativas por chave (IP, e-mail) em uma janela de tempo. Os contadores
 * ficam na memória desta instância do servidor.
 */
@ApplicationScoped
public class RateLimiter {

	static final int MAX_KEYS = 100000;

	private final Map<String, Window> windows = new LinkedHashMap<String, Window>();

	/** Reserva uma tentativa, se o limite ainda não foi atingido. */
	public synchronized boolean tryAcquire(String key, int limit, long windowMs) {
		long now = this.now();
		Window window = this.windows.get(key);
		if (window == null || window.end <= now) {
			this.windows.remove(key);
			this.evict(now);
			window = new Window(now + windowMs);
			this.windows.put(key, window);
		}
		if (window.count >= limit) {
			return false;
		}
		window.count++;
		return true;
	}

	/** Devolve uma tentativa reservada que não deve contar. */
	public synchronized void release(String key) {
		Window window = this.windows.get(key);
		if (window != null && --window.count <= 0) {
			this.windows.remove(key);
		}
	}

	public synchronized void reset(String key) {
		this.windows.remove(key);
	}

	synchronized int size() {
		return this.windows.size();
	}

	/** Descarta as janelas vencidas e, se ainda não houver espaço, as mais antigas. */
	private void evict(long now) {
		if (this.windows.size() < MAX_KEYS) {
			return;
		}
		Iterator<Window> iterator = this.windows.values().iterator();
		while (iterator.hasNext()) {
			if (iterator.next().end <= now) {
				iterator.remove();
			}
		}
		iterator = this.windows.values().iterator();
		while (this.windows.size() >= MAX_KEYS && iterator.hasNext()) {
			iterator.next();
			iterator.remove();
		}
	}

	protected long now() {
		return System.currentTimeMillis();
	}

	private static final class Window {
		private final long end;
		private int count = 0;

		private Window(long end) {
			this.end = end;
		}
	}
}
