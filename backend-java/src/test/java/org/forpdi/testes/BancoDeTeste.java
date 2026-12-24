package org.forpdi.testes;

import java.io.Serializable;
import java.util.UUID;

import org.hibernate.SessionFactory;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.cfg.Configuration;
import org.junit.rules.ExternalResource;

import br.com.caelum.vraptor.boilerplate.HibernateDAO;
import br.com.caelum.vraptor.boilerplate.factory.SessionManager;

/**
 * Banco H2 em memória com os mapeamentos reais do hibernate.cfg.xml. Permite
 * testar as consultas de verdade, inclusive o isolamento entre instituições.
 */
public class BancoDeTeste extends ExternalResource {

	private SessionFactory factory;
	private SessionManager sessionManager;
	private HibernateDAO dao;

	@Override
	protected void before() {
		Configuration config = new Configuration().configure("hibernate.cfg.xml");
		config.setProperty("hibernate.connection.url", "jdbc:h2:mem:" + UUID.randomUUID()
				+ ";MODE=LEGACY;DB_CLOSE_DELAY=-1;NON_KEYWORDS=END,VALUE,USER,KEY,YEAR,MONTH,DAY");
		config.setProperty("hibernate.connection.username", "sa");
		config.setProperty("hibernate.connection.password", "");
		config.setProperty("hibernate.connection.driver_class", "org.h2.Driver");
		config.setProperty("hibernate.dialect", "org.hibernate.dialect.H2Dialect");
		config.setProperty("hibernate.hbm2ddl.auto", "create");
		config.setProperty("hibernate.cache.use_second_level_cache", "false");
		config.setProperty("hibernate.cache.region.factory_class",
				"org.hibernate.cache.internal.NoCachingRegionFactory");
		config.getProperties().remove("connection.provider_class");
		config.getProperties().remove("hibernate.connection.provider_class");
		this.factory = config.buildSessionFactory(
				new StandardServiceRegistryBuilder().applySettings(config.getProperties()).build());
		this.novaRequisicao();
	}

	@Override
	protected void after() {
		this.sessionManager.closeSession();
		this.factory.close();
	}

	/** Descarta a sessão do Hibernate, como acontece entre duas requisições. */
	public void novaRequisicao() {
		if (this.sessionManager != null) {
			this.sessionManager.closeSession();
		}
		this.sessionManager = new SessionManager(this.factory);
		this.dao = new HibernateDAO(this.sessionManager);
	}

	public HibernateDAO dao() {
		return this.dao;
	}

	public SessionFactory factory() {
		return this.factory;
	}

	public SessionManager sessionManager() {
		return this.sessionManager;
	}

	public <E extends Serializable> E salvar(E entidade) {
		this.dao.persist(entidade);
		return entidade;
	}
}
