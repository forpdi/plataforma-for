package org.forpdi.testes;

import java.io.File;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.forpdi.system.IndexController;

import br.com.caelum.vraptor.Controller;
import br.com.caelum.vraptor.Delete;
import br.com.caelum.vraptor.Get;
import br.com.caelum.vraptor.Path;
import br.com.caelum.vraptor.Post;
import br.com.caelum.vraptor.Put;

/** Localiza todos os endpoints da aplicação. */
public final class Rotas {

	private static final List<Class<? extends Annotation>> ANOTACOES = Arrays.asList(Get.class, Post.class, Put.class,
			Delete.class, Path.class);

	private Rotas() {
	}

	public static List<Method> todas() {
		List<Method> rotas = new ArrayList<>();
		try {
			File raiz = new File(IndexController.class.getProtectionDomain().getCodeSource().getLocation().toURI());
			procurar(raiz, raiz, rotas);
		} catch (URISyntaxException | ClassNotFoundException ex) {
			throw new AssertionError(ex);
		}
		Collections.sort(rotas, (a, b) -> a.toString().compareTo(b.toString()));
		return rotas;
	}

	private static void procurar(File raiz, File pasta, List<Method> rotas) throws ClassNotFoundException {
		for (File arquivo : pasta.listFiles()) {
			if (arquivo.isDirectory()) {
				procurar(raiz, arquivo, rotas);
			} else if (arquivo.getName().endsWith("Controller.class")) {
				String nome = raiz.toURI().relativize(arquivo.toURI()).getPath().replace(".class", "").replace('/', '.');
				Class<?> classe = Class.forName(nome, false, Rotas.class.getClassLoader());
				if (classe.isAnnotationPresent(Controller.class)) {
					for (Method metodo : classe.getDeclaredMethods()) {
						if (ehRota(metodo)) {
							rotas.add(metodo);
						}
					}
				}
			}
		}
	}

	private static boolean ehRota(Method metodo) {
		for (Class<? extends Annotation> anotacao : ANOTACOES) {
			if (metodo.isAnnotationPresent(anotacao)) {
				return true;
			}
		}
		return false;
	}
}
