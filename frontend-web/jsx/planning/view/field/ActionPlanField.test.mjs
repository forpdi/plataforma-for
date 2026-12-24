import assert from "node:assert/strict";
import { test } from "node:test";
import { abrir } from "../../../../jsx_forrisco/core/util/tela.mjs";

const acao = (id, checked) => ({ id, checked, description: "Ação " + id, responsible: "Ana", begin: "01/03/2026 00:00:00", end: "30/04/2026 00:00:00" });

test("editar um plano de ação mantém se ele está concluído", async () => {
	const tela = await abrir("jsx/planning/view/field/ActionPlanField.jsx", { levelInstanceId: 1, newFunc() {} }, ["Validation"]);
	const store = tela.store("ActionPlan");
	store.responder("listActionPlanRetrieved", { data: [acao(1, true), acao(2, false)], total: 2 });
	for (const [posicao, id, concluida] of [[0, 1, true], [1, 2, false]]) {
		tela.instancia.editActionPlan(id, posicao);
		assert.equal(tela.instancia.refs.checkEdit.checked, concluida);
		tela.clicarEm(".accepted-budget");
		assert.deepEqual([store.enviados.at(-1).data.id, store.enviados.at(-1).data.checked], [id, concluida]);
		tela.instancia.cancelNewActionPlan();
	}
	tela.instancia.editActionPlan(1, 0);
	tela.instancia.newActionPlan();
	assert.equal(tela.instancia.state.checked, false, "o novo não herda a conclusão do que estava em edição");
});
