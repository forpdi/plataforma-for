import assert from "node:assert/strict";
import { test } from "node:test";
import moment from "moment";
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

test("o formulário aberto é um só, e as datas canceladas não voltam", async () => {
	const tela = await abrir("jsx/planning/view/field/ActionPlanField.jsx", { levelInstanceId: 1, newFunc() {} }, ["Validation"]);
	const store = tela.store("ActionPlan");
	store.responder("listActionPlanRetrieved", { data: [acao(1, true), acao(2, false)], total: 2 });
	tela.instancia.newActionPlan();
	tela.instancia.editActionPlan(1, 0);
	assert.equal(tela.elemento.querySelectorAll(".accepted-budget").length, 1);
	tela.instancia.onChangeInit("formAlertErrorBeginEdit", moment("2026-02-15"));
	tela.instancia.cancelNewActionPlan();
	tela.instancia.editActionPlan(1, 0);
	tela.clicarEm(".accepted-budget");
	assert.equal(store.enviados.at(-1).data.begin, "01/03/2026");
	store.responder("actionPlanEdited", { responseText: "" });
	assert.equal(tela.avisos.length, 1);
	assert.equal(tela.sucessos.length, 0);
	assert.ok(tela.instancia.refs.descricaoEdit, "a recusa mantém a linha aberta");
	store.responder("actionPlanEdited", { data: { ...acao(1, true), description: "Nova" } });
	assert.deepEqual(tela.instancia.state.actionPlans.map(({ description }) => description), ["Nova", "Ação 2"]);
	store.responder("actionPlanSavedSuccess", { responseText: "x", responseJSON: { message: "Sem conexão" } });
	assert.equal(tela.avisos.at(-1), "Sem conexão");
	assert.equal(tela.instancia.state.actionPlans.length, 2);
	tela.fechar();
	assert.equal(store.quantosOuvem(), 0);
});
