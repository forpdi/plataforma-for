package org.forpdi.testes;

import java.io.Serializable;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import org.forpdi.core.tenancy.TenantLoadListener;
import org.forpdi.core.tenancy.TenantViolationException;
import org.forpdi.core.tenancy.TenantWriteListener;
import org.forpdi.system.SafeLinkListener;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.hibernate.engine.jdbc.connections.internal.DriverManagerConnectionProviderImpl;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.event.service.spi.EventListenerRegistry;
import org.hibernate.event.spi.EventType;
import org.hibernate.event.spi.PostLoadEvent;
import org.hibernate.metadata.ClassMetadata;
import org.hibernate.persister.entity.EntityPersister;
import org.junit.rules.ExternalResource;

import br.com.caelum.vraptor.boilerplate.HibernateDAO;
import br.com.caelum.vraptor.boilerplate.factory.SessionManager;

/**
 * Banco H2 em memória com os mapeamentos reais do hibernate.cfg.xml. Permite
 * testar as consultas de verdade, inclusive o isolamento entre instituições.
 */
public class BancoDeTeste extends ExternalResource {

	/** Consultas que carregaram registros de outra instituição e foram interrompidas. */
	protected final List<TenantViolationException> violacoes = new ArrayList<>();
	private SessionFactory factory;
	private SessionManager sessionManager;
	private HibernateDAO dao;

	@Override
	protected void before() {
		String url = "jdbc:h2:mem:" + UUID.randomUUID()
				+ ";MODE=LEGACY;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=20000;NON_KEYWORDS=END,VALUE,USER,KEY,YEAR,MONTH,DAY";
		compararComoOMysql(url);
		Configuration config = new Configuration().configure("hibernate.cfg.xml");
		config.setProperty("hibernate.connection.url", url);
		config.setProperty("hibernate.connection.username", "sa");
		config.setProperty("hibernate.connection.password", "");
		config.setProperty("hibernate.connection.driver_class", "org.h2.Driver");
		config.setProperty("hibernate.dialect", "org.hibernate.dialect.H2Dialect");
		config.setProperty("hibernate.hbm2ddl.auto", "create");
		config.setProperty("hibernate.cache.use_second_level_cache", "false");
		config.setProperty("hibernate.cache.region.factory_class",
				"org.hibernate.cache.internal.NoCachingRegionFactory");
		config.setProperty("hibernate.connection.provider_class", DriverManagerConnectionProviderImpl.class.getName());
		this.factory = config.buildSessionFactory();
		((SessionFactoryImplementor) this.factory).getServiceRegistry().getService(EventListenerRegistry.class)
				.appendListeners(EventType.POST_LOAD, new TenantLoadListener() {
					private static final long serialVersionUID = 1L;

					@Override
					public void onPostLoad(PostLoadEvent event) {
						try {
							super.onPostLoad(event);
						} catch (TenantViolationException ex) {
							violacoes.add(ex);
							throw ex;
						}
					}
				});
		TenantWriteListener.register(this.factory);
		SafeLinkListener.register(this.factory);
		this.novaRequisicao();
	}

	/** Sem diferenciar maiúsculas nem acentos, como o utf8mb3_general_ci. Só dá para definir com o banco vazio. */
	private static void compararComoOMysql(String url) {
		try (Connection conexao = DriverManager.getConnection(url, "sa", ""); Statement comando = conexao.createStatement()) {
			comando.execute("SET COLLATION PORTUGUESE STRENGTH PRIMARY");
		} catch (SQLException ex) {
			throw new IllegalStateException(ex);
		}
	}

	@Override
	protected void after() {
		this.novaRequisicao();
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

	public Collection<ClassMetadata> entidades() {
		return ((SessionFactoryImplementor) this.factory).getMetamodel().entityPersisters().values().stream()
				.map(EntityPersister::getClassMetadata).collect(Collectors.toList());
	}

	public boolean entidade(Class<?> tipo) {
		return ((SessionFactoryImplementor) this.factory).getMetamodel().entityPersisters().containsKey(tipo.getName());
	}

	public SessionManager sessionManager() {
		return this.sessionManager;
	}

	public <E extends Serializable> E salvar(E entidade) {
		this.dao.persist(entidade);
		return entidade;
	}
}
