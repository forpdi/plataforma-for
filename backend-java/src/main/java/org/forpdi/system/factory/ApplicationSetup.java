package org.forpdi.system.factory;

import java.io.File;
import java.util.Scanner;

import javax.ejb.Startup;
import javax.enterprise.context.ApplicationScoped;
import javax.enterprise.event.Observes;
import javax.inject.Inject;
import javax.servlet.ServletContext;

import org.forpdi.core.tenancy.TenantLoadListener;
import org.forpdi.system.SafeLinkListener;
import org.forpdi.planning.fields.budget.BudgetElement;
import org.hibernate.Criteria;
import org.hibernate.criterion.Restrictions;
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

		try {
			ClassLoader classLoader = getClass().getClassLoader();
			String resourcesPath = classLoader.getResource("budget_simulation.txt").getFile();
			resourcesPath = resourcesPath.replace("%20", " ");
			File file = new File(resourcesPath);
			
			Scanner scanner = new Scanner(file);
			while (scanner.hasNextLine()) {
				String line = scanner.nextLine();
				String subAction = line.split(" ")[0];
				Criteria criteria = dao.newCriteria(BudgetElement.class).add(Restrictions.eq("subAction", subAction));
				BudgetElement simulation = (BudgetElement) criteria.uniqueResult();
				if (simulation == null) {
					simulation = new BudgetElement();
					simulation.setSubAction(subAction);
				}
				simulation.setDeleted(false);

				Double planned = Double.valueOf(line.split(" ")[1]);
				Double committed = Double.valueOf(line.split(" ")[2]);
				Double conducted = Double.valueOf(line.split(" ")[3]);
				//simulation.setCommitted(planned);
				//simulation.setConducted(committed);
				//simulation.setPlanned(conducted);
				dao.persist(simulation);
			}
			scanner.close();
		} catch (Exception e) {
			e.printStackTrace();
		}

		LOG.info("Application setup completed.");
		mngr.closeSession();
	}
}
