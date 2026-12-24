package org.forrisco.core.policy;

import java.util.HashMap;
import java.util.Map;

/**
 * Relaciona os rótulos de probabilidade e de impacto de antes e de depois da edição de
 * uma política. Os dois eixos ficam separados porque podem usar os mesmos nomes entre
 * si e os mesmos nomes dos graus de risco.
 */
public class PolicyLabels {

	private final Map<String, String> probabilities = new HashMap<>();
	private final Map<String, String> impacts = new HashMap<>();

	/** @throws IllegalArgumentException se uma das matrizes for inválida */
	public PolicyLabels(Policy before, Policy after) {
		RiskMatrix oldMatrix = new RiskMatrix(before);
		RiskMatrix newMatrix = new RiskMatrix(after);
		for (int line = 0; line < Math.min(before.getNline(), after.getNline()); line++) {
			this.probabilities.put(oldMatrix.probability(line), newMatrix.probability(line));
		}
		for (int column = 0; column < Math.min(before.getNcolumn(), after.getNcolumn()); column++) {
			this.impacts.put(oldMatrix.impact(column), newMatrix.impact(column));
		}
	}

	/** Rótulo atual da probabilidade, ou o próprio valor se ele não estava na matriz. */
	public String probability(String label) {
		return this.probabilities.getOrDefault(label, label);
	}

	/** Rótulo atual do impacto, ou o próprio valor se ele não estava na matriz. */
	public String impact(String label) {
		return this.impacts.getOrDefault(label, label);
	}
}
