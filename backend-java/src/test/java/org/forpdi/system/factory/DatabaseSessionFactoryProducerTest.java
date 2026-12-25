package org.forpdi.system.factory;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.util.Properties;

import org.junit.After;
import org.junit.Test;

public class DatabaseSessionFactoryProducerTest {

	private static final List<String> PUBLICADAS = Arrays.asList("conf/docker.dev.properties:docker12345",
			"conf/docker.dev.properties:forpdiforpdiforpdi");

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

	/**
	 * O docker.dev.properties é o das versões anteriores, sem nenhuma mudança: vale para quem mantém o docker-compose.yml
	 * antigo e não causa conflito no "git pull" de quem o editou. O compose atual gera a senha do banco.
	 */
	@Test
	public void repositorioNaoTemOutrasSenhas() throws Exception {
		for (String arquivo : new String[] { "dev.properties", "conf/docker.dev.properties" }) {
			Properties config = new Properties();
			Path caminho = Paths.get(arquivo);
			try (InputStream input = Files.newInputStream(caminho)) {
				config.load(input);
			}
			for (String chave : config.stringPropertyNames()) {
				assertFalse(arquivo + ": " + chave, chave.endsWith("password") && !config.getProperty(chave).isEmpty()
						&& !PUBLICADAS.contains(arquivo + ":" + config.getProperty(chave)));
			}
		}
	}

	/** O 9.7.0, o 9.7.1 e o 26.7.0 têm alertas da Oracle que os verificadores de dependências não apontam. */
	@Test
	public void driverDoMySQLNaoTemAlertaConhecido() throws Exception {
		java.sql.Driver driver = new com.mysql.cj.jdbc.Driver();
		int versao = driver.getMajorVersion() * 100 + driver.getMinorVersion();
		assertTrue("Versão " + versao, versao >= 2610);
	}

	/** CVE-2026-0603: a linha 5.6 do Hibernate não terá correção, então a parte vulnerável não vai no WAR. */
	@Test
	public void hibernateNaoTemAEstrategiaVulneravel() {
		for (String classe : new String[] { "InlineIdsOrClauseBulkIdStrategy", "InlineIdsInClauseBulkIdStrategy", "InlineIdsSubSelectValueListBulkIdStrategy" }) {
			assertThrows(ClassNotFoundException.class, () -> Class.forName("org.hibernate.hql.spi.id.inline." + classe));
		}
	}
}
