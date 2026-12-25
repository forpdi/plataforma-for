package org.forpdi.core.properties;

import static org.junit.Assert.assertEquals;

import org.junit.After;
import org.junit.Test;

public class SystemConfigsTest {

	@After
	public void limpar() {
		System.clearProperty("teste.preenchida");
		System.clearProperty("teste.vazia");
	}

	/** O docker-compose.yml passa em branco o que não foi definido. As variáveis deste teste estão no pom.xml. */
	@Test
	public void variavelEmBrancoValeComoNaoDefinida() {
		assertEquals("", System.getenv("TESTE_VAZIA"));
		assertEquals("padrão", SystemConfigs.getConfig("teste.vazia", "padrão"));
		System.setProperty("teste.vazia", "da JVM");
		System.setProperty("teste.preenchida", "da JVM");
		assertEquals("da JVM", SystemConfigs.getConfig("teste.vazia", "padrão"));
		assertEquals("do ambiente", SystemConfigs.getConfig("teste.preenchida", "padrão"));
	}
}
