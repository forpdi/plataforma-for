import assert from "node:assert/strict";
import { test } from "node:test";
import { abrir } from "../../../../jsx_forrisco/core/util/tela.mjs";

test("o sinal de menos tira da composição o indicador clicado", async () => {
	const indicador = id => ({ id, name: "Indicador " + id, plan: { parent: { name: "PDI" } } });
	const tela = await abrir("jsx/planning/widget/plan/AggregateIndicator.jsx", { selfId: 9, calculationType: 0, visualization: false,
		indicatorsList: [{ aggregate: indicador(2), percentage: 70 }, { aggregate: indicador(4), percentage: 30 }] });
	tela.store("Structure").responder("indicatorsretrivied", { data: [1, 2, 3, 4].map(indicador) });
	tela.clicarEm(".fpdi-indicator-item-selected"); // o primeiro da lista é o 2
	assert.deepEqual(tela.instancia.state.selectedIndicators.map(({ id, deleted, percentage }) => [id, !!deleted, percentage]), [[2, true, 0], [4, false, 30]]);
	assert.equal(tela.instancia.state.total, 30);
});
