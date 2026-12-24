import assert from "node:assert/strict";
import { test } from "node:test";
import { abrir } from "../../../../jsx_forrisco/core/util/tela.mjs";

globalThis.EnvInfo = { company: { id: 1 } };
const elemento = id => ({ id, subAction: "Ação " + id, budgetLoa: 100, balanceAvailable: 90, linkedObjects: 0 });

test("excluir um elemento orçamentário não troca o que está em edição", async () => {
	const tela = await abrir("jsx/planning/view/budget/BudgetElement.jsx");
	const store = tela.store("Budget");
	store.responder("budgetElementRetrivied", { data: [1, 2, 3].map(elemento) });
	tela.instancia.editBudget(2, 1);
	tela.instancia.deleteBudget(1, 0);
	store.responder("budgetElementDeleted", { success: true });
	assert.equal(tela.elemento.querySelector("input").value, "Ação 2");
});

test("excluir um orçamento não troca o que está em edição", async () => {
	const data = [1, 2, 3].map(id => ({ budgetLoa: 100, balanceAvailable: 90,
		budget: { id, name: "Orçamento " + id, subAction: "Ação " + id, committed: 1, realized: 1, budgetElement: { id: 9 } } }));
	const tela = await abrir("jsx/planning/view/field/BudgetField.jsx", { data });
	const store = tela.store("Budget");
	store.responder("budgetElementRetrivied", { data: [elemento(9)] });
	tela.instancia.editBudget(2, 1);
	tela.instancia.deleteBudget(1, 9, 1, 0);
	store.responder("budgetDeleted", { success: true });
	assert.equal(tela.elemento.querySelector("input").value, "Orçamento 2");
});
