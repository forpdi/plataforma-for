package org.forpdi.core.jobs;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.forpdi.core.company.Company;
import org.forpdi.core.company.CompanyBS;
import org.forpdi.core.company.CompanyDomain;
import org.forpdi.testes.Cenario;
import org.hibernate.SessionFactory;
import org.junit.After;
import org.junit.Rule;
import org.junit.Test;

import com.sun.net.httpserver.HttpServer;

public class DailyInspectionTaskTest {

	@Rule
	public Cenario cenario = new Cenario();

	@After
	public void limpar() {
		System.clearProperty("sys.baseurl");
	}

	@Test
	public void executaUmaVezPorInstituicaoComAChaveInterna() throws Exception {
		Company a = cenario.instituicao("A");
		CompanyDomain primeiro = cenario.dominio(a, "a.edu.br");
		cenario.dominio(a, "outro.a.edu.br");
		CompanyDomain b = cenario.dominio(cenario.instituicao("B"), "b.edu.br");
		cenario.fixar(SessionFactory.class, cenario.factory());

		List<String> dominios = Collections.synchronizedList(new ArrayList<String>());
		HttpServer servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		servidor.createContext("/app/api/", troca -> {
			boolean autorizada = InternalTaskKey.matches(troca.getRequestHeaders().getFirst(InternalTaskKey.HEADER));
			if (autorizada && troca.getRequestURI().getPath().endsWith("goalsInspection")) {
				dominios.add(troca.getRequestHeaders().getFirst(InternalTaskKey.DOMAIN_HEADER));
			}
			troca.sendResponseHeaders(200, -1);
			troca.close();
		});
		servidor.start();
		try {
			System.setProperty("sys.baseurl", "http://127.0.0.1:" + servidor.getAddress().getPort() + "/app/");
			new DailyInspectionTask().execute();
		} finally {
			servidor.stop(0);
		}
		Collections.sort(dominios);
		assertEquals(Arrays.asList(primeiro.getId().toString(), b.getId().toString()), dominios);
	}

	@Test
	public void dominioInformadoSoValeComAChaveInterna() {
		CompanyDomain a = cenario.dominio(cenario.instituicao("A"), "a.edu.br");
		cenario.em(null).cabecalho(InternalTaskKey.DOMAIN_HEADER, a.getId().toString());
		assertNull(cenario.executarBS(CompanyBS.class).currentDomain());
		cenario.cabecalho(InternalTaskKey.HEADER, "chute");
		assertNull(cenario.executarBS(CompanyBS.class).currentDomain());
		cenario.cabecalho(InternalTaskKey.HEADER, InternalTaskKey.value());
		assertEquals(a.getId(), cenario.executarBS(CompanyBS.class).currentDomain().getId());
	}
}
