import assert from "node:assert/strict";
import { test } from "node:test";
import { abrir } from "../../../core/util/tela.mjs";

/** O servidor grava o mês do histórico de monitoramento de 0 a 11. */
test("o gráfico mostra o mês atual e os anteriores no lugar certo", async () => {
	const hoje = new Date();
	const registro = (month, year, estado, quantity) => ({ month, year, estado, quantity, unit: { id: 1 } });
	const tela = await abrir("jsx_forrisco/dashboard/view/graphic/GraphicMonitor.jsx", {
		planId: 1, unit: -1, units: [], displayGraph() {},
		level: ["em dia", "próximo a vencer", "atrasado"].map((level, color) => ({ level, color })),
		history: [registro(hoje.getMonth(), hoje.getFullYear(), "em dia", 2), registro(hoje.getMonth(), hoje.getFullYear(), "atrasado", 1),
			registro(11, hoje.getFullYear() - 1, "próximo a vencer", 3), registro(0, hoje.getFullYear() - 1, "em dia", 4)]
	});
	assert.deepEqual(tela.instancia.state.data.at(-1).slice(1), [2, 0, 1]);
	assert.equal(tela.instancia.state.data.length, hoje.getMonth() + 2);
	tela.instancia.refreshMonitorsHistory(hoje.getFullYear() - 1, -1);
	assert.deepEqual(tela.instancia.state.data.at(-1), ["dez", 0, 3, 0]);
	assert.deepEqual(tela.instancia.state.data[1], ["jan", 4, 0, 0]);
});
