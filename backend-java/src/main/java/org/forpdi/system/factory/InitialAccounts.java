package org.forpdi.system.factory;

import java.util.Date;

import org.forpdi.core.properties.SystemConfigs;
import org.forpdi.core.company.CompanyUser;
import org.forpdi.core.user.User;
import org.forpdi.core.user.UserRecoverRequest;
import org.forpdi.core.user.auth.PasswordHasher;
import org.forpdi.core.user.auth.PasswordPolicy;
import org.forpdi.core.user.auth.SecureTokens;
import org.forpdi.core.user.auth.UserAccessToken;
import org.forpdi.core.user.authz.AccessLevels;
import org.hibernate.criterion.Restrictions;
import org.jboss.logging.Logger;

import br.com.caelum.vraptor.boilerplate.HibernateDAO;

/**
 * Cria o administrador do sistema na primeira execução. Se ele ainda usar a senha padrão das versões
 * anteriores, que é pública, ela só serve para criar outra no próximo acesso (UserController.login).
 */
class InitialAccounts {

	static final String PASSWORD_CONFIG = "admin.initial.password";
	static final String ADMIN_EMAIL = "admin@forpdi.org";
	/** Contas de desenvolvedores que as versões anteriores criavam em toda instalação. */
	private static final String[] OLD_ACCOUNTS = { "gustavo@forpdi.org", "everton@forpdi.org", "guilherme@forpdi.org" };
	private static final Logger LOG = Logger.getLogger(InitialAccounts.class);

	private final HibernateDAO dao;

	InitialAccounts(HibernateDAO dao) {
		this.dao = dao;
	}

	void setup() {
		User admin = this.find(ADMIN_EMAIL);
		if (admin == null) {
			admin = new User();
			admin.setEmail(ADMIN_EMAIL);
			admin.setName("Administrador ForPDI");
			admin.setCreation(new Date());
			admin.setAccessLevel(AccessLevels.SYSTEM_ADMIN.getLevel());
			String configured = this.configuredPassword();
			this.replacePassword(admin, configured == null ? this.generatePassword() : configured);
		} else if (PasswordHasher.matches(PasswordPolicy.PUBLISHED, admin.getPassword())) {
			LOG.warnf("%s ainda usa a senha padrão, que é pública. Entre com ela o quanto antes: o sistema vai pedir outra.", ADMIN_EMAIL);
			String configured = this.configuredPassword();
			this.replacePassword(admin, configured == null ? PasswordPolicy.PUBLISHED : configured); // encerra as sessões abertas
		}
		if (!admin.isActive()) { // as versões anteriores deixavam esta conta com o cadastro pendente
			admin.setActive(true);
			this.dao.persist(admin);
		}
		for (String email : OLD_ACCOUNTS) {
			User user = this.find(email);
			if (user != null && PasswordHasher.matches(PasswordPolicy.PUBLISHED, user.getPassword())) {
				LOG.warnf("A conta %s usava a senha padrão, que é pública. O acesso dela foi removido.", email);
				user.setAccessLevel(AccessLevels.NONE.getLevel());
				this.replacePassword(user, null);
			}
		}
	}

	/**
	 * Nas contas de versões anteriores não há registro de quem definiu a senha. Se a pessoa
	 * participa de uma só instituição, a senha passa a valer apenas nela.
	 */
	void limitOldPasswords() {
		this.dao.execute(session -> {
			for (Object row : session.createQuery("select user.id, min(company.id) from " + CompanyUser.class.getName()
					+ " where user.passwordCompany is null group by user.id having count(*) = 1").list()) {
				session.createQuery("update " + User.class.getName() + " set passwordCompany = :company where id = :id")
						.setParameter("company", ((Object[]) row)[1]).setParameter("id", ((Object[]) row)[0])
						.executeUpdate();
			}
			session.createQuery("update " + User.class.getName() + " set passwordCompany = " + User.OWN_PASSWORD
					+ " where passwordCompany is null")
					.executeUpdate();
		});
	}

	private User find(String email) {
		return (User) this.dao.newCriteria(User.class).add(Restrictions.eq("email", email)).uniqueResult();
	}

	private void replacePassword(User user, String password) {
		user.setPassword(password == null ? null : PasswordHasher.hash(password));
		this.dao.persist(user);
		this.dao.execute(session -> {
			session.createQuery("delete from " + UserAccessToken.TABLE + " where user = :user")
					.setParameter("user", user).executeUpdate();
			session.createQuery("update " + UserRecoverRequest.TABLE + " set used = true where user = :user")
					.setParameter("user", user).executeUpdate();
		});
	}

	/** @return a senha definida por quem instalou, ou null se não houver uma aceitável */
	private String configuredPassword() {
		String configured = SystemConfigs.getConfig(PASSWORD_CONFIG, null);
		if (configured == null) {
			return null;
		}
		String error = PasswordPolicy.PUBLISHED.equals(configured) ? "É a senha padrão." : PasswordPolicy.validate(configured);
		if (error != null) {
			LOG.errorf("A configuração %s foi ignorada: %s", PASSWORD_CONFIG, error);
			return null;
		}
		return configured;
	}

	private String generatePassword() {
		String generated = SecureTokens.generate().substring(0, 24);
		LOG.warnf("Senha inicial de %s: %s. Troque-a no primeiro acesso.", ADMIN_EMAIL, generated);
		return generated;
	}
}
