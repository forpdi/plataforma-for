package org.forpdi.system.factory;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import jakarta.ejb.Startup;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.BeforeDestroyed;
import jakarta.enterprise.context.Initialized;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.inject.Inject;
import jakarta.servlet.ServletContext;

import org.forpdi.core.tenancy.TenantAwareDAO;
import org.forpdi.core.tenancy.TenantLoadListener;
import org.forpdi.core.tenancy.TenantWriteListener;
import org.forpdi.planning.fields.budget.BudgetBS;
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
	private static final long SHUTDOWN_WAIT = TimeUnit.SECONDS.toMillis(30);

	private SessionFactory sessionFactory;
	private LegacyUploads legacyUploads;
	private LegacyPictures legacyPictures;
	/** Visível para os testes. */
	Thread mover;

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
		SessionManager mngr = new SessionManager(this.sessionFactory);
		FileStorage published = new FileStorage(context.getInitParameter(Controladora.URL_UPLOAD_FILE));
		this.legacyUploads = new LegacyUploads(new HibernateDAO(mngr), published, ArchiveBS.privateStorage());
		this.legacyPictures = new LegacyPictures(new HibernateDAO(mngr), published, ArchiveBS.privateStorage());
		context.setAttribute(SecurityFilter.UPDATING, true);
		this.mover = new Thread(() -> {
			try {
				attempt(mngr, "Os anexos antigos não foram retirados da pasta pública.", () -> {
					this.legacyUploads.renewLinks();
					this.legacyUploads.move();
				});
				attempt(mngr, "As imagens antigas continuam com o nome antigo.", this.legacyPictures::rename);
			} finally {
				context.removeAttribute(SecurityFilter.UPDATING);
			}
		}, "anexos-antigos");
		this.mover.setDaemon(true);
		this.mover.start();
	}

	@FunctionalInterface
	private interface Step {
		void run() throws IOException;
	}

	/** Cada passo tem a própria sessão: a falha de um não impede o outro. */
	private static void attempt(SessionManager mngr, String failure, Step step) {
		try {
			step.run();
		} catch (IOException | RuntimeException ex) {
			LOG.error(failure, ex);
		} finally {
			mngr.closeSession();
		}
	}

	/**
	 * Sem isto, uma nova implantação começaria com a mudança anterior ainda em andamento. Um
	 * PreDestroy não serve: o SessionFactory já poderia estar fechado.
	 */
	public void stopAtShutdown(@Observes @BeforeDestroyed(ApplicationScoped.class) ServletContext context) {
		if (this.mover == null) {
			return;
		}
		this.legacyUploads.stop();
		this.legacyPictures.stop();
		try {
			this.mover.join(SHUTDOWN_WAIT);
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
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
		new SharedStructures(dao).separate(); // depende da instituição das estruturas
		new LegacyPercentages(dao).upgrade();
		BudgetBS.settleAll(dao);
		new BorrowedIndicators(dao).report();
		new CrossedLinks(dao).report();

		LOG.info("Application setup completed.");
		mngr.closeSession();
	}
}
