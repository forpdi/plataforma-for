package org.forpdi.system.factory;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.apache.commons.lang3.StringEscapeUtils;

/**
 * Acha nos textos os endereços das imagens das versões anteriores. Em um nome, "?" também vale por um acento, que um
 * servidor antigo sem UTF-8 não conseguia gravar no disco.
 */
class PictureCitations {

	static final String PHOTO = "imageicon-";
	private static final String END = "(?=[\"'<>()\\[\\]*?#\u00a0\\p{Pi}\\p{Pf}\\\\\\s]|&(?:quot|lt|gt|nbsp|#160);|[.,;:!]+(?:[\\s<\"']|$)|$)";
	/** O começo de um endereço completo, até a pasta pública. */
	private static final Pattern ORIGIN = Pattern.compile("(?i)=[\"']\\s*(?:https?:)?//([^/:?#\"'<>\\s]+)[^\"'<>]*$|(?:https?:)?//([^/:?#\"'<>()\\s;]+)[^\"'<>()\\s;]*$");
	/** Um endereço não tem mais do que isto antes da pasta, e procurar em um texto longo inteiro seria lento. */
	private static final int MAX_ORIGIN = 500;
	private static final Pattern PERCENT_ENCODED = Pattern.compile("(?:%[0-9a-fA-F]{2})+");
	private static final Pattern MARKDOWN_ESCAPE = Pattern.compile("\\\\(?=\\p{Punct})");
	private static final Pattern PARENT_FOLDER = Pattern.compile("/+[^/\\s\"'<>]+/+\\.\\./+");
	private static final Pattern MENTION = Pattern.compile("(?i)upload[/\\\\]+(?:\\.[/\\\\]+)*(?=-|" + PHOTO + ")");
	private static final Pattern PHOTO_NAME = Pattern.compile(PHOTO + "[\\w-]*");
	/** O que transforma um nome em outro, maior: "-.tif" em "-.tiff", ou "-.a.png" em "-.a.png.jpg". */
	private static final Pattern LONGER = Pattern.compile("\\w|\\.\\w");
	/** Quantas vezes um texto pode estar codificado. */
	private static final int MAX_READINGS = 12;
	private static final List<UnaryOperator<String>> READING_STEPS = List.of(
			text -> StringEscapeUtils.unescapeHtml4(text).replace("&apos;", "'"),
			text -> PERCENT_ENCODED.matcher(text)
					.replaceAll(codes -> Matcher.quoteReplacement(URLDecoder.decode(codes.group(), StandardCharsets.UTF_8))),
			text -> MARKDOWN_ESCAPE.matcher(text).replaceAll(""),
			text -> PARENT_FOLDER.matcher(text).replaceAll("/"));

	private final Map<String, String> names;
	private final Set<String> hosts;
	private final List<String> textImages;
	private final Pattern pattern;

	/**
	 * @param names os nomes trocados, do antigo para o novo
	 * @param kept  os que estão na pasta, mesmo que não tenham sido trocados: um deles pode começar como outro
	 * @param hosts os endereços deste servidor, sem a porta
	 */
	PictureCitations(Map<String, String> names, Set<String> kept, Set<String> hosts) {
		this.names = names;
		this.hosts = hosts;
		this.textImages = Stream.concat(names.keySet().stream(), kept.stream()).distinct().filter(name -> !name.startsWith(PHOTO))
				.sorted(Comparator.comparing(String::length).reversed().thenComparing(name -> name.contains("?")))
				.collect(Collectors.toList());
		this.pattern = Pattern.compile("(?<![\\w-])(upload/+)(?:(" + PHOTO_NAME + ")" + this.textImages.stream()
				.map(name -> "|(" + formsOf(name) + ")").collect(Collectors.joining()) + ")" + END);
	}

	/** O editor grava o nome como ele é, com entidades do HTML ou, se a imagem foi copiada e colada, codificado. */
	private static String formsOf(String name) {
		return name.codePoints().mapToObj(Character::toString).map(letter -> {
			if (letter.matches("[\\w-]")) {
				return letter;
			}
			String forms = Stream.of(letter, StringEscapeUtils.escapeHtml4(letter), "&#" + letter.codePointAt(0) + ";").map(Pattern::quote)
					.collect(Collectors.joining("|")) + "|(?i:" + percentEncoded(letter) + ")";
			return "(?:" + forms + (letter.equals("?") ? "|[^\\x00-\\x7F]|&\\w+;|(?i:%[C-F][0-9A-F](?:%[89AB][0-9A-F])+)" : "") + ")";
		}).collect(Collectors.joining());
	}

	private static String percentEncoded(String letter) {
		StringBuilder encoded = new StringBuilder();
		for (byte part : letter.getBytes(StandardCharsets.UTF_8)) {
			encoded.append(String.format("%%%02X", part));
		}
		return encoded.toString();
	}

	/** @param found recebe os nomes antigos que foram trocados */
	String replace(String text, Set<String> found) {
		return this.pattern.matcher(text).replaceAll(citation -> {
			String name = this.nameOf(citation);
			String storedName = this.names.get(name);
			if (storedName == null || !this.isLocal(text.substring(Math.max(0, citation.start() - MAX_ORIGIN), citation.start()))) {
				return Matcher.quoteReplacement(citation.group());
			}
			found.add(name);
			return Matcher.quoteReplacement(citation.group(1) + storedName);
		});
	}

	private String nameOf(MatchResult citation) {
		if (citation.group(2) != null) {
			return citation.group(2);
		}
		int group = 3;
		while (citation.group(group) == null) {
			group++;
		}
		return this.textImages.get(group - 3);
	}

	private boolean isLocal(String before) {
		Matcher origin = ORIGIN.matcher(before);
		if (!origin.find()) {
			return true;
		}
		String host = origin.group(1) == null ? origin.group(2) : origin.group(1);
		return this.hosts.contains(host.toLowerCase(Locale.ROOT));
	}

	/** @return os nomes que o texto cita ou pode estar citando, de qualquer jeito que um navegador entenda */
	static Set<String> mentioned(String text, Set<String> names) {
		Set<String> mentioned = new HashSet<>();
		for (String reading : names.isEmpty() ? Set.<String>of() : readings(text)) {
			Matcher mention = MENTION.matcher(reading);
			while (mention.find()) {
				String address = reading.substring(mention.end());
				Matcher photo = PHOTO_NAME.matcher(address);
				if (photo.lookingAt()) {
					names.stream().filter(photo.group()::equals).forEach(mentioned::add);
				} else {
					names.stream().filter(name -> startsWith(address, name)).forEach(mentioned::add);
				}
			}
		}
		return mentioned;
	}

	/** O texto como está e como um navegador o leria, também depois de o Markdown virar HTML. Cada passo só acrescenta. */
	private static Set<String> readings(String text) {
		Set<String> readings = new LinkedHashSet<>();
		readings.add(text);
		String reading = text;
		for (int before = 0; before < readings.size() && readings.size() < MAX_READINGS;) {
			before = readings.size();
			for (UnaryOperator<String> step : READING_STEPS) {
				reading = step.apply(reading);
				readings.add(reading);
			}
		}
		return readings;
	}

	private static boolean startsWith(String address, String name) {
		if (address.length() < name.length()) {
			return false;
		}
		for (int i = 0; i < name.length(); i++) {
			char letter = address.charAt(i);
			if (letter != name.charAt(i) && !(name.charAt(i) == '?' && letter > 127)) {
				return false;
			}
		}
		return !LONGER.matcher(address.substring(name.length())).lookingAt();
	}
}
