package org.forpdi.system.factory;

import jakarta.ejb.Startup;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.Initialized;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.inject.Inject;
import jakarta.servlet.ServletContext;

import org.forpdi.core.tenancy.TenantAwareDAO;
import org.forpdi.core.tenancy.TenantLoadListener;
import org.forpdi.core.tenancy.TenantWriteListener;
import org.forpdi.system.ArchiveBS;
import org.forpdi.system.FileStorage;
import org.forpdi.system.SafeLinkListener;
import org.forpdi.system.SecurityFilter;
import org.hibernate.SessionFactory;
import org.jboss.logging.Logger;

import com.controladora.base.Controladora;

import br.com.caelum.vraptor.boilerplate.HibernateDAO;
import br.com.caelum.vraptor.boilerplate.factory.SessionFactoryProducer;
import br.com.caelum.vraptor.boilerplate.factory.SessionManager;
import br.com.caelum.vraptor.boilerplate.util.CryptManager;

@ApplicationScoped
@Startup
public class ApplicationSetup {

	private static final Logger LOG = Logger.getLogger(ApplicationSetup.class);

	private SessionFactory sessionFactory;
	/** Visível para os testes. */
	Thread legacyUploads;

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

	/**
	 * Em segundo plano, porque com muitos arquivos o WildFly desistiria de iniciar a aplicação. Até
	 * o fim, o SecurityFilter recusa as requisições: ninguém altera um anexo que está sendo movido.
	 */
	public void initializeAtStartup(@Observes @Initialized(ApplicationScoped.class) ServletContext context) {
		FileStorage published = new FileStorage(context.getInitParameter(Controladora.URL_UPLOAD_FILE));
		context.setAttribute(SecurityFilter.UPDATING, true);
		this.legacyUploads = new Thread(() -> {
			try {
				this.moveLegacyUploads(published);
			} finally {
				context.removeAttribute(SecurityFilter.UPDATING);
			}
		}, "anexos-antigos");
		this.legacyUploads.setDaemon(true);
		this.legacyUploads.start();
	}

	private void moveLegacyUploads(FileStorage published) {
		SessionManager mngr = new SessionManager(this.sessionFactory);
		try {
			LegacyUploads uploads = new LegacyUploads(new HibernateDAO(mngr), published, ArchiveBS.privateStorage());
			uploads.renewLinks();
			uploads.move();
		} catch (RuntimeException ex) {
			LOG.error("Os anexos antigos não foram retirados da pasta pública.", ex);
		} finally {
			mngr.closeSession();
		}
	}

	@Inject
	public ApplicationSetup(SessionFactoryProducer factoryProducer, BeanManager beans) {
		requireTenantIsolation(beans);
		factoryProducer.initialize("hibernate.cfg.xml");
		this.sessionFactory = factoryProducer.getInstance();
		registerListeners(this.sessionFactory);
		
		// Usado apenas para conferir os hashes de senha antigos.
		CryptManager.updateSalt("@2b_A", "7-!x$");

		SessionManager mngr = new SessionManager(this.sessionFactory);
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
