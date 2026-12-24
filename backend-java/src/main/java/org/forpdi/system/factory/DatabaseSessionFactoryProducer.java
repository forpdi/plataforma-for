package org.forpdi.system.factory;

import org.forpdi.core.properties.SystemConfigs;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;

import br.com.caelum.vraptor.boilerplate.factory.SessionFactoryProducer;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;
import jakarta.enterprise.inject.Specializes;

/**
 * Conecta ao banco com os dados do {@link SystemConfigs}. Assim, a senha pode vir do
 * ambiente (DB_PASSWORD) e não precisa ficar gravada no WAR.
 */
@Specializes
@ApplicationScoped
public class DatabaseSessionFactoryProducer extends SessionFactoryProducer {

	private SessionFactory factory;

	@Override
	public void initialize(String configurationFile) {
		this.factory = configure(configurationFile == null ? HIBERNATE_CFG_FILE : configurationFile)
				.buildSessionFactory();
	}

	static Configuration configure(String configurationFile) {
		Configuration config = new Configuration().configure(configurationFile);
		config.setProperty("hibernate.connection.url", String.format(
				"jdbc:mysql://%s:%s/%s?autoReconnect=true&connectionTimeZone=America/Sao_Paulo",
				SystemConfigs.getConfig("db.host", "localhost"), SystemConfigs.getConfig("db.port", "3306"),
				SystemConfigs.getConfig("db.name", "forpdi_db")));
		config.setProperty("hibernate.connection.username", SystemConfigs.getConfig("db.username", "forpdi"));
		config.setProperty("hibernate.connection.password", SystemConfigs.getConfig("db.password", ""));
		return config;
	}

	@Override
	@Produces
	public SessionFactory getInstance() {
		if (this.factory == null) {
			this.initialize(null);
		}
		return this.factory;
	}

	@Override
	@PreDestroy
	public void close() {
		if (this.factory != null) {
			this.factory.close();
			this.factory = null;
		}
	}
}
