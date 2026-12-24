package org.forpdi.system.factory;

import jakarta.ejb.Startup;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.inject.Inject;
import jakarta.servlet.ServletContext;

import org.forpdi.core.tenancy.TenantAwareDAO;
import org.forpdi.core.tenancy.TenantLoadListener;
import org.forpdi.core.tenancy.TenantWriteListener;
import org.forpdi.system.SafeLinkListener;
import org.hibernate.SessionFactory;
import org.jboss.logging.Logger;

import br.com.caelum.vraptor.boilerplate.HibernateDAO;
import br.com.caelum.vraptor.boilerplate.factory.SessionFactoryProducer;
import br.com.caelum.vraptor.boilerplate.factory.SessionManager;
import br.com.caelum.vraptor.boilerplate.util.CryptManager;

@ApplicationScoped
@Startup
public class ApplicationSetup {

	private static final Logger LOG = Logger.getLogger(ApplicationSetup.class);

	protected ApplicationSetup() {
	}

	/** Sem o TenantAwareDAO, cada instituição veria os dados das demais. Nesse caso, a aplicação não inicia. */
	static void requireTenantIsolation(BeanManager beans) {
		Class<?> active = beans.resolve(beans.getBeans(HibernateDAO.class)).getBeanClass();
		if (active != TenantAwareDAO.class) {
			throw new IllegalStateException("O isolamento entre instituições não está ativo: " + active.getName());
		}
	}

	/** Conferências feitas em toda leitura e gravação. */
	static void registerListeners(SessionFactory factory) {
		TenantLoadListener.register(factory);
		TenantWriteListener.register(factory);
		SafeLinkListener.register(factory);
	}

	public void initializeAtStartup(@Observes ServletContext context) {

	}

	@Inject
	public ApplicationSetup(SessionFactoryProducer factoryProducer, BeanManager beans) {
		requireTenantIsolation(beans);
		factoryProducer.initialize("hibernate.cfg.xml");
		registerListeners(factoryProducer.getInstance());
		
		// Usado apenas para conferir os hashes de senha antigos.
		CryptManager.updateSalt("@2b_A", "7-!x$");

		SessionManager mngr = new SessionManager(factoryProducer.getInstance());
		HibernateDAO dao = new HibernateDAO(mngr);
		InitialAccounts accounts = new InitialAccounts(dao);
		accounts.setup();
		accounts.limitOldPasswords();

		OwnerlessRecords ownerless = new OwnerlessRecords(dao);
		ownerless.assignCompanies();
		ownerless.assignArchives(); // depende da instituição dos processos

		LOG.info("Application setup completed.");
		mngr.closeSession();
	}
}
