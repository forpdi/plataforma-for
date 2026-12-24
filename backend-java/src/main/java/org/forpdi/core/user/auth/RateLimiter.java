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

	/** Registra uma tentativa e informa se ela está dentro do limite. */
	public synchronized boolean tryAcquire(String key, int limit, long windowMs) {
		long now = this.now();
		Window window = this.windows.get(key);
		if (window == null || window.end <= now) {
			this.windows.remove(key);
			this.evict(now);
			window = new Window(now + windowMs);
			this.windows.put(key, window);
		}
		window.count++;
		return window.count <= limit;
	}

	/** Informa se a chave já atingiu o limite, sem registrar uma tentativa. */
	public synchronized boolean isExhausted(String key, int limit) {
		Window window = this.windows.get(key);
		return window != null && window.end > this.now() && window.count >= limit;
	}

	public synchronized void reset(String key) {
		this.windows.remove(key);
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
