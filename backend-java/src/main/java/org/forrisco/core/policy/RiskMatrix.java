package org.forrisco.core.policy;

import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.forpdi.core.abstractions.BusinessRuleException;

/**
 * Matriz de risco de uma política, gravada como texto no formato
 * <code>[linha,coluna]rótulo;</code>. Cada linha começa pelo rótulo da probabilidade,
 * seguido dos graus de risco. A última linha tem só os rótulos de impacto.
 */
public class RiskMatrix {

	private static final Pattern LABEL = Pattern.compile("\\[([^\\]]*)\\]");
	private static final Pattern EDGES = Pattern.compile("(?U)^\\s+|\\s+$");

	private final int lines;
	private final int columns;
	private final String[] cells;

	/** @throws IllegalArgumentException se a matriz não tiver o tamanho da política */
	public RiskMatrix(Policy policy) {
		this.lines = policy.getNline();
		this.columns = policy.getNcolumn();
		if (policy.getMatrix() == null || this.lines <= 0 || this.columns <= 0) {
			throw new BusinessRuleException("A matriz de risco da política não é válida.");
		}
		String[] raw = policy.getMatrix().split(";");
		if (raw.length != this.lines * this.columns + this.lines + this.columns) {
			throw new BusinessRuleException("A matriz de risco da política não é válida.");
		}
		this.cells = new String[raw.length];
		for (int i = 0; i < raw.length; i++) {
			int end = raw[i].indexOf(']');
			if (end < 0) {
				throw new BusinessRuleException("A matriz de risco da política não é válida.");
			}
			this.cells[i] = clean(raw[i].substring(end + 1));
		}
	}

	/** Confere a política antes de gravar: a matriz precisa poder ser lida de volta. */
	public static void requireValid(Policy policy) {
		Stream<String> labels = Stream.of(policy.getProbability(), policy.getImpact())
				.map(text -> text == null ? "" : LABEL.matcher(text).replaceAll("$1"));
		if (Stream.concat(labels, Stream.of(policy.getRisk_level()[0])).anyMatch(name -> name.contains("]") || name.contains(";"))) {
			throw new BusinessRuleException("Os nomes dos graus, das probabilidades e dos impactos não podem ter “]” nem “;”.");
		}
		new RiskMatrix(policy).requireLabelsOf(policy);
	}

	/** Os nomes digitados com espaços antes ou depois são os mesmos sem eles. */
	public static String clean(String label) {
		return label == null ? "" : EDGES.matcher(label).replaceAll("");
	}

	/**
	 * Confere se a matriz só usa os graus, as probabilidades e os impactos da própria política. Se um deles foi
	 * renomeado sem gerar a matriz de novo, os riscos ficariam sem grau.
	 */
	private void requireLabelsOf(Policy policy) {
		Set<String> probabilities = new HashSet<>();
		Set<String> impacts = new HashSet<>();
		Set<String> levels = new HashSet<>();
		for (int line = 0; line < this.lines; line++) {
			probabilities.add(this.probability(line));
			for (int column = 0; column < this.columns; column++) {
				levels.add(this.cells[line * (this.columns + 1) + column + 1]);
			}
		}
		for (int column = 0; column < this.columns; column++) {
			impacts.add(this.impact(column));
		}
		for (String level : policy.getRisk_level()[0]) {
			levels.remove(clean(level));
		}
		if (!levels.isEmpty() || !probabilities.equals(labels(policy.getProbability()))
				|| !impacts.equals(labels(policy.getImpact()))) {
			throw new BusinessRuleException("A matriz de risco não corresponde aos graus, às probabilidades e aos impactos"
					+ " informados. Gere a matriz de novo e escolha os valores que faltarem.");
		}
	}

	/** Os rótulos são gravados como <code>[Baixa][Alta]</code>. */
	private static Set<String> labels(String text) {
		Set<String> labels = new HashSet<>();
		Matcher matcher = LABEL.matcher(text == null ? "" : text);
		while (matcher.find()) {
			labels.add(clean(matcher.group(1)));
		}
		return labels;
	}

	public String probability(int line) {
		return this.cells[line * (this.columns + 1)];
	}

	public String impact(int column) {
		return this.cells[this.lines * (this.columns + 1) + column];
	}

	/** Grau de risco para os rótulos informados, ou <code>null</code> se algum não existir. */
	public String level(String probability, String impact) {
		for (int line = 0; line < this.lines; line++) {
			for (int column = 0; column < this.columns; column++) {
				if (this.probability(line).equals(clean(probability)) && this.impact(column).equals(clean(impact))) {
					return this.cells[line * (this.columns + 1) + column + 1];
				}
			}
		}
		return null;
	}
}
