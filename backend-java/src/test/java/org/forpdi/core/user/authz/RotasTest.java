package org.forpdi.core.user.authz;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;

import org.forpdi.core.jobs.InternalTaskKey;
import org.forpdi.core.jobs.ScheduledNotificationController;
import org.forpdi.system.IndexController;
import org.forpdi.testes.Cenario;
import org.junit.Rule;
import org.junit.Test;

import br.com.caelum.vraptor.Controller;
import br.com.caelum.vraptor.Delete;
import br.com.caelum.vraptor.Get;
import br.com.caelum.vraptor.Path;
import br.com.caelum.vraptor.Post;
import br.com.caelum.vraptor.Put;

/** Garante que nenhum endpoint novo fique público por esquecimento. */
public class RotasTest {

	private static final List<Class<? extends Annotation>> ROTAS = Arrays.asList(Get.class, Post.class, Put.class,
			Delete.class, Path.class);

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
		for (Class<?> controller : controllers()) {
			for (Method metodo : controller.getDeclaredMethods()) {
				if (!ehRota(metodo)) {
					continue;
				}
				rotas++;
				String nome = controller.getSimpleName() + "." + metodo.getName();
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

	private static boolean ehRota(Method metodo) {
		for (Class<? extends Annotation> rota : ROTAS) {
			if (metodo.isAnnotationPresent(rota)) {
				return true;
			}
		}
		return false;
	}

	private static List<Class<?>> controllers() throws Exception {
		File raiz = new File(IndexController.class.getProtectionDomain().getCodeSource().getLocation().toURI());
		List<Class<?>> encontrados = new ArrayList<>();
		procurar(raiz, raiz, encontrados);
		return encontrados;
	}

	private static void procurar(File raiz, File pasta, List<Class<?>> encontrados) throws Exception {
		for (File arquivo : pasta.listFiles()) {
			if (arquivo.isDirectory()) {
				procurar(raiz, arquivo, encontrados);
			} else if (arquivo.getName().endsWith("Controller.class")) {
				String nome = raiz.toURI().relativize(arquivo.toURI()).getPath().replace(".class", "").replace('/', '.');
				Class<?> classe = Class.forName(nome, false, RotasTest.class.getClassLoader());
				if (classe.isAnnotationPresent(Controller.class)) {
					encontrados.add(classe);
				}
			}
		}
	}
}
