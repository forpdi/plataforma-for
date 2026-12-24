package org.forrisco.core.policy;

import org.forpdi.core.abstractions.BusinessRuleException;

/**
 * Matriz de risco de uma política, gravada como texto no formato
 * <code>[linha,coluna]rótulo;</code>. Cada linha começa pelo rótulo da probabilidade,
 * seguido dos graus de risco. A última linha tem só os rótulos de impacto.
 */
public class RiskMatrix {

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
			this.cells[i] = raw[i].substring(end + 1);
		}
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
				if (this.probability(line).equals(probability) && this.impact(column).equals(impact)) {
					return this.cells[line * (this.columns + 1) + column + 1];
				}
			}
		}
		return null;
	}
}
