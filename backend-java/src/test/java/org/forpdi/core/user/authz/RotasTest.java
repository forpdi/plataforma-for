package org.forpdi.core.user.authz;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;

import org.forpdi.core.jobs.InternalTaskKey;
import org.forpdi.core.jobs.ScheduledNotificationController;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Rotas;
import org.junit.Rule;
import org.junit.Test;


/** Garante que nenhum endpoint novo fique público por esquecimento. */
public class RotasTest {

	/** Ao incluir um endpoint aqui, confira se ele expõe só dados públicos da instituição atual. */
	private static final List<String> PUBLICOS = Arrays.asList(
			"DashboardController.communityInfoTable", "DashboardController.communityPlanDetails",
			"DashboardController.listLevelSonsForGraph",
			"IndexController.envInfo", "IndexController.errors", "IndexController.index",
			"PlanController.listMacros", "PlanController.listMacrosArchived", "PlanController.listPlans",
			"StructureController.listLevelSonsForFilter",
			"UserController.canRegister", "UserController.canReset", "UserController.fetchSession",
			"UserController.isLogged", "UserController.login", "UserController.logout", "UserController.logoutAjax",
			"UserController.registerUser", "UserController.requestRecover", "UserController.resetUserPassword");

	@Rule
	public Cenario cenario = new Cenario();

	@Test
	public void todoEndpointDeclaraQuemPodeAcessar() throws Exception {
		List<String> semDeclaracao = new ArrayList<>();
		TreeSet<String> publicos = new TreeSet<>();
		int rotas = 0;
		for (Method metodo : Rotas.todas()) {
			rotas++;
			String nome = metodo.getDeclaringClass().getSimpleName() + "." + metodo.getName();
			int declaracoes = 0;
			declaracoes += metodo.isAnnotationPresent(Permissioned.class) ? 1 : 0;
			declaracoes += metodo.isAnnotationPresent(InternalTask.class) ? 1 : 0;
			declaracoes += metodo.isAnnotationPresent(PublicAccess.class) ? 1 : 0;
			if (declaracoes != 1) {
				semDeclaracao.add(nome);
			}
			if (metodo.isAnnotationPresent(PublicAccess.class)) {
				publicos.add(nome);
			}
		}
		assertTrue("Encontrou os controllers: " + rotas, rotas > 200);
		assertEquals(new ArrayList<String>(), semDeclaracao);
		assertEquals(new TreeSet<>(PUBLICOS), publicos);
	}

	@Test
	public void semAnotacaoOAcessoEhNegado() {
		assertEquals(401, cenario.executar(SemAnotacao.class, "acao").status());
	}

	@Test
	public void tarefaInternaExigeAChaveDaAplicacao() {
		assertEquals(401, cenario.executar(ScheduledNotificationController.class, "inspectPlansMaturity").status());
		cenario.cabecalho(InternalTaskKey.HEADER, "chute");
		assertEquals(401, cenario.executar(ScheduledNotificationController.class, "inspectPlansMaturity").status());
	}

	public static class SemAnotacao {
		public void acao() {
			throw new AssertionError("Não deveria executar");
		}
	}
}
