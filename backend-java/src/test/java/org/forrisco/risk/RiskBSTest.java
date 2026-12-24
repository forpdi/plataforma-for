package org.forrisco.risk;

import static org.junit.Assert.assertEquals;

import java.util.Date;

import org.junit.Test;

public class RiskBSTest {

	private static final long HORA = 1000 * 60 * 60;

	private static int situacao(String periodicidade, long horas) {
		return RiskBS.riskState(periodicidade, new Date(System.currentTimeMillis() - horas * HORA));
	}

	/** Dias do período e quantos dias antes do fim o risco passa a "próximo de vencer". */
	@Test
	public void situacaoAcompanhaOFimDoPeriodo() {
		Object[][] periodos = { { "Semanal", 7, 2 }, { "Quinzenal", 15, 7 }, { "Mensal", 30, 7 }, { "Bimestral", 60, 21 },
				{ "Trimestral", 90, 21 }, { "Semestral", 180, 30 }, { "Anual", 360, 30 } };
		for (Object[] periodo : periodos) {
			String nome = (String) periodo[0];
			long fim = 24L * (Integer) periodo[1];
			long aviso = fim - 24L * (Integer) periodo[2];
			assertEquals(nome + " em dia", 0, situacao(nome, aviso - 1));
			assertEquals(nome + " próximo de vencer", 1, situacao(nome, aviso + 1));
			assertEquals(nome + " próximo de vencer", 1, situacao(nome, fim - 1));
			assertEquals(nome + " vencido", 2, situacao(nome, fim + 1));
		}
		assertEquals(0, situacao("Diária", 16));
		assertEquals(1, situacao("Diária", 18));
		assertEquals(2, situacao("Diária", 25));
	}
}
