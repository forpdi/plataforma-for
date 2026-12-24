package org.forpdi.core.tenancy;

/** Acesso a um registro que não pertence à instituição da requisição. */
public class TenantViolationException extends RuntimeException {
	private static final long serialVersionUID = 1L;

	public TenantViolationException(String message) {
		super(message);
	}
}
