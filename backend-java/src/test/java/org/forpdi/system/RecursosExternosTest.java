package org.forpdi.system;

import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.Test;

/** Conteúdo de outros servidores não pode entrar nas respostas nem nos e-mails. */
public class RecursosExternosTest {

	/** Domínios que o projeto usou e que não estão mais registrados: qualquer pessoa pode assumi-los. */
	private static final Pattern ABANDONADOS = Pattern.compile("cloud\\.progolden\\.com\\.br|//(www\\.)?forrisco\\.org");
	private static final Pattern CARGA = Pattern
			.compile("(src=|url\\(|\\.src\\s*=)\\s*[\"'(]*\\s*(https?:)?//[a-z]", Pattern.CASE_INSENSITIVE);

	private static List<Path> arquivos() throws IOException {
		List<Path> encontrados = new ArrayList<>();
		try (Stream<Path> arvore = Files.walk(Paths.get("src/main"))) {
			encontrados.addAll(arvore.filter(arquivo -> arquivo.toString().matches(".*\\.(java|jsp|html|properties)$"))
					.collect(Collectors.toList()));
		}
		return encontrados;
	}

	private static List<String> ocorrencias(Pattern padrao) throws IOException {
		List<String> encontradas = new ArrayList<>();
		for (Path arquivo : arquivos()) {
			Matcher matcher = padrao.matcher(new String(Files.readAllBytes(arquivo), StandardCharsets.UTF_8));
			if (matcher.find()) {
				encontradas.add(arquivo + ": " + matcher.group());
			}
		}
		return encontradas;
	}

	@Test
	public void naoUsaDominiosAbandonados() throws IOException {
		assertTrue(ocorrencias(ABANDONADOS).toString(), ocorrencias(ABANDONADOS).isEmpty());
	}

	@Test
	public void naoCarregaConteudoDeOutrosServidores() throws IOException {
		assertTrue(ocorrencias(CARGA).toString(), ocorrencias(CARGA).isEmpty());
	}
}
