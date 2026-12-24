package org.forpdi.system.factory;

import jakarta.ejb.Startup;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import jakarta.servlet.ServletContext;

import org.forpdi.core.tenancy.TenantLoadListener;
import org.forpdi.system.SafeLinkListener;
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

	public void initializeAtStartup(@Observes ServletContext context) {

	}

	@Inject
	public ApplicationSetup(SessionFactoryProducer factoryProducer) {
		factoryProducer.initialize("hibernate.cfg.xml");
		TenantLoadListener.register(factoryProducer.getInstance());
		SafeLinkListener.register(factoryProducer.getInstance());
		
		// Usado apenas para conferir os hashes de senha antigos.
		CryptManager.updateSalt("@2b_A", "7-!x$");

		SessionManager mngr = new SessionManager(factoryProducer.getInstance());
		HibernateDAO dao = new HibernateDAO(mngr);
		new InitialAccounts(dao).setup();

		new OwnerlessRecords(dao).assignCompanies();

		LOG.info("Application setup completed.");
		mngr.closeSession();
	}
}
