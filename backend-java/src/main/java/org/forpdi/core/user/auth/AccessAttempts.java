package org.forpdi.core.user.auth;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.servlet.http.HttpServletRequest;

import org.forpdi.core.user.User;
import org.forpdi.core.user.UserBS;

/**
 * Limita as tentativas de login e de recuperação de senha. Cada tentativa é reservada
 * antes de ser avaliada: contar as falhas só depois deixaria passar as simultâneas.
 */
@RequestScoped
public class AccessAttempts {

	private static final long LOGIN_WINDOW = 15L * 60 * 1000;
	private static final long RECOVER_WINDOW = 60L * 60 * 1000;
	private static final int MAX_FAILURES_PER_ACCOUNT_AND_IP = 5;
	/** Maior que o limite por conta, porque uma instituição inteira pode sair pelo mesmo IP. */
	private static final int MAX_FAILURES_PER_IP = 100;
	/** Alto o bastante para que terceiros não bloqueiem a conta com facilidade. */
	private static final int MAX_FAILURES_PER_ACCOUNT = 50;
	private static final int MAX_DUPLICATES_PER_ACCOUNT = 10;
	private static final int MAX_RECOVERIES_PER_IP = 20;
	private static final int MAX_RECOVERIES_PER_ACCOUNT = 3;

	@Inject private RateLimiter limiter;
	@Inject private UserBS bs;
	@Inject private HttpServletRequest request;

	/** O que esta requisição reservou. */
	private final List<String> reserved = new ArrayList<>();

	/** @return false se algum limite foi atingido e a senha nem deve ser conferida */
	public boolean startLogin(String email) {
		User user = this.bs.existsByEmail(email);
		String ip = this.request.getRemoteAddr();
		String account = accountKey(user, email);
		// Tentativas de terceiros não podem bloquear quem já usa a conta neste endereço.
		boolean allowed = (this.reserve("login-ip:" + ip, MAX_FAILURES_PER_IP)
				|| this.isKnown(user, ip) && this.reserve("login-ip-conhecido:" + ip, MAX_FAILURES_PER_IP))
				&& this.reserve("login:" + ip + ":" + account, MAX_FAILURES_PER_ACCOUNT_AND_IP)
				&& (this.reserve("login-conta:" + account, MAX_FAILURES_PER_ACCOUNT) || this.isKnown(user, ip));
		if (!allowed) {
			this.giveBack();
		}
		return allowed;
	}

	private boolean isKnown(User user, String ip) {
		return user != null && this.bs.hasRecentAccessFrom(user, ip);
	}

	private boolean reserve(String key, int limit) {
		return this.limiter.tryAcquire(key, limit, LOGIN_WINDOW) && this.reserved.add(key);
	}

	private void giveBack() {
		this.reserved.forEach(this.limiter::release);
		this.reserved.clear();
	}

	/** A senha estava certa: a tentativa reservada não conta como falha. */
	public void loginSucceeded(User user) {
		String attempt = "login:" + this.request.getRemoteAddr() + ":" + accountKey(user, user.getEmail());
		this.giveBack();
		this.limiter.reset(attempt);
	}

	/** Quem abriu o link enviado ao próprio e-mail e trocou a senha não precisa esperar para entrar com ela. */
	public void passwordReset(User user) {
		String account = accountKey(user, user.getEmail());
		this.limiter.reset("login:" + this.request.getRemoteAddr() + ":" + account);
		this.limiter.reset("login-conta:" + account);
	}

	/**
	 * A recusa de um e-mail, CPF ou celular repetido revela que ele está cadastrado.
	 *
	 * @return false se a pessoa já recebeu recusas demais
	 */
	public boolean startProfileChange(User user) {
		return this.limiter.tryAcquire("perfil:" + user.getId(), MAX_DUPLICATES_PER_ACCOUNT, LOGIN_WINDOW);
	}

	/** Os dados não eram de outra pessoa: a tentativa reservada não conta. */
	public void profileChangeAccepted(User user) {
		this.limiter.release("perfil:" + user.getId());
	}

	/** @return false se algum limite de pedidos de recuperação de senha foi atingido */
	public boolean startRecovery(String email) {
		String account = accountKey(this.bs.existsByEmail(email), email);
		return this.limiter.tryAcquire("recuperar-ip:" + this.request.getRemoteAddr(), MAX_RECOVERIES_PER_IP, RECOVER_WINDOW)
				&& this.limiter.tryAcquire("recuperar-conta:" + account, MAX_RECOVERIES_PER_ACCOUNT, RECOVER_WINDOW);
	}

	/**
	 * O MySQL ignora acentos, maiúsculas e espaços ao comparar e-mails. A chave usa o e-mail
	 * cadastrado, para que as variações dele não contem como contas diferentes.
	 */
	static String accountKey(User user, String email) {
		return SecureTokens.digest(simplify(user == null ? email : user.getEmail()));
	}

	/** O texto sem acentos, espaços nem maiúsculas: o que o MySQL compara. */
	public static String simplify(String email) {
		return Normalizer.normalize(String.valueOf(email), Normalizer.Form.NFKD)
				.replaceAll("[\\p{M}\\p{Z}\\p{C}]", "").toLowerCase(Locale.ROOT);
	}
}
