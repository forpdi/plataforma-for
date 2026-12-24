package org.forpdi.system.factory;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.util.Properties;

import org.junit.After;
import org.junit.Test;

public class DatabaseSessionFactoryProducerTest {

	@After
	public void limpar() {
		System.clearProperty("db.host");
		System.clearProperty("db.password");
	}

	@Test
	public void dadosDaConexaoVemDoAmbiente() {
		System.setProperty("db.host", "banco.interno");
		System.setProperty("db.password", "senha-do-ambiente");
		Properties config = DatabaseSessionFactoryProducer.configure("hibernate.cfg.xml").getProperties();
		assertTrue(config.getProperty("hibernate.connection.url").startsWith("jdbc:mysql://banco.interno:3306/"));
		assertEquals("senha-do-ambiente", config.getProperty("hibernate.connection.password"));
	}

	/** Os testes usam o H2, que já trabalha assim. No MySQL, o padrão é REPEATABLE READ. */
	@Test
	public void quemEsperaPorUmBloqueioVeOQueFoiGravado() {
		assertEquals(String.valueOf(Connection.TRANSACTION_READ_COMMITTED), DatabaseSessionFactoryProducer
				.configure("hibernate.cfg.xml").getProperties().getProperty("hibernate.connection.isolation"));
	}

	@Test
	public void repositorioNaoTemSenhas() throws Exception {
		for (String arquivo : new String[] { "dev.properties", "conf/docker.dev.properties" }) {
			Properties config = new Properties();
			Path caminho = Paths.get(arquivo);
			try (InputStream input = Files.newInputStream(caminho)) {
				config.load(input);
			}
			for (String chave : config.stringPropertyNames()) {
				assertFalse(arquivo + ": " + chave, chave.endsWith("password") && !config.getProperty(chave).isEmpty());
			}
		}
	}
}
