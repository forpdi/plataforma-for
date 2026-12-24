package org.forpdi.core.abstractions;

import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.Test;

/** Regras do código dos controllers que o compilador não confere. */
public class RespostasTest {

	private static final Pattern RECUSA = Pattern.compile("^this\\.(fail|forbidden|notFound)\\(.*\\);$");

	private static List<Path> controllers() throws IOException {
		try (Stream<Path> arquivos = Files.walk(Paths.get("src/main/java"))) {
			return arquivos.filter(arquivo -> arquivo.toString().endsWith("Controller.java")).collect(Collectors.toList());
		}
	}

	/**
	 * fail() não interrompe o método. Depois dele deve vir um return, ou então o método
	 * deve terminar sem executar mais nada.
	 */
	@Test
	public void recusaInterrompeOMetodo() throws IOException {
		List<String> falhas = new ArrayList<>();
		for (Path arquivo : controllers()) {
			List<String> linhas = new ArrayList<>();
			List<Integer> numeros = new ArrayList<>();
			List<String> originais = Files.readAllLines(arquivo, StandardCharsets.UTF_8);
			for (int i = 0; i < originais.size(); i++) {
				String linha = originais.get(i).trim();
				if (!linha.isEmpty() && !linha.startsWith("//")) {
					linhas.add(linha);
					numeros.add(i + 1);
				}
			}
			for (int i = 0; i < linhas.size(); i++) {
				if (RECUSA.matcher(linhas.get(i)).matches() && executaMaisAlgo(linhas, i + 1)) {
					falhas.add(arquivo.getFileName() + ":" + numeros.get(i));
				}
			}
		}
		assertTrue("fail() sem return: " + falhas, falhas.isEmpty());
	}

	/** Segue a execução a partir da linha, saindo dos blocos, até um return ou o fim do método. */
	private static boolean executaMaisAlgo(List<String> linhas, int inicio) {
		int i = inicio;
		while (i < linhas.size()) {
			String linha = linhas.get(i);
			if (linha.startsWith("return") || linha.startsWith("break") || linha.startsWith("continue")) {
				return false;
			}
			if (linha.startsWith("}") && (linha.contains("else") || linha.contains("catch") || linha.contains("finally"))) {
				i = fimDoBloco(linhas, i);
			} else if (linha.equals("}")) {
				i++;
			} else {
				// Fora de qualquer bloco: anotação, javadoc ou declaração do próximo membro.
				return !(linha.startsWith("@") || linha.startsWith("/**") || linha.startsWith("/*")
						|| linha.matches("^(public|private|protected)\\b.*"));
			}
		}
		return false;
	}

	/** Posição da linha que fecha o bloco aberto na linha informada, sem consumi-la. */
	private static int fimDoBloco(List<String> linhas, int abertura) {
		int nivel = 1;
		int i = abertura + 1;
		for (; i < linhas.size(); i++) {
			String linha = linhas.get(i).replaceAll("\"(\\\\.|[^\"])*\"", "");
			for (char c : linha.toCharArray()) {
				if (c == '{') {
					nivel++;
				} else if (c == '}') {
					nivel--;
					if (nivel == 0) {
						return i;
					}
				}
			}
		}
		return i;
	}
}
