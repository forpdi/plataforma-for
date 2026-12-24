package org.forpdi.core.user.auth;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class RateLimiterTest {

	private long agora = 1000;
	private final RateLimiter limiter = new RateLimiter() {
		@Override
		protected long now() {
			return agora;
		}
	};

	@Test
	public void bloqueiaDepoisDoLimiteELiberaAoFimDaJanela() {
		assertTrue(limiter.tryAcquire("a", 2, 500));
		assertFalse(limiter.isExhausted("a", 2));
		assertTrue(limiter.tryAcquire("a", 2, 500));
		assertTrue(limiter.isExhausted("a", 2));
		assertFalse(limiter.tryAcquire("a", 2, 500));
		assertTrue("Outra chave não é afetada", limiter.tryAcquire("b", 2, 500));

		agora += 500;
		assertFalse(limiter.isExhausted("a", 2));
		assertTrue(limiter.tryAcquire("a", 2, 500));
	}

	@Test
	public void naoCresceSemLimite() {
		for (int i = 0; i < RateLimiter.MAX_KEYS + 10; i++) {
			limiter.tryAcquire("chave-" + i, 1, 1000000);
		}
		assertFalse("As chaves mais antigas saem primeiro", limiter.isExhausted("chave-0", 1));
		assertTrue(limiter.isExhausted("chave-" + RateLimiter.MAX_KEYS, 1));
	}
}
