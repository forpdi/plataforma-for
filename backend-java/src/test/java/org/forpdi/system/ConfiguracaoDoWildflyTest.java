package org.forpdi.system;

import static org.junit.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.Test;

public class ConfiguracaoDoWildflyTest {

	/** Os Apaches já instalados não informam nenhuma senha: exigir uma os deixaria sem o sistema. */
	@Test
	public void aSenhaDoAjpSoEhExigidaDeQuemADefine() throws Exception {
		List<String> comandos = Files.readAllLines(Path.of("conf/wildfly.cli"));
		assertTrue(comandos.contains("/system-property=io.undertow.ajp.REQUIRE_AJP_SECRET:add(value=false)"));
		assertTrue(comandos.contains("/system-property=io.undertow.ajp.AJP_SECRET:add(value=\"${env.AJP_SECRET:}\")"));
	}
}
