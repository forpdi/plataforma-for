import assert from "node:assert/strict";
import { test } from "node:test";
import { abrir } from "../../../../core/util/tela.mjs";

test("desistir de excluir um item ou subitem não repete os avisos da próxima exclusão", async () => {
	for (const [arquivo, excluir, evento] of [["item/DetailPlanRiskItem", "onDeleteItem", "deletePlanRiskItem"],
		["item/subitem/DetailPlanRiskSubItem", "onDelete", "deletePlanRiskSubItem"]]) {
		const tela = await abrir("jsx_forrisco/planning/view/plan/" + arquivo + ".jsx", { params: { planRiskId: 1, itemId: 2, subItemId: 3 }, location: { pathname: "/x" } });
		const store = tela.store("PlanRiskItem");
		const antes = store.enviados.length;
		tela.negar();
		tela.instancia[excluir]();
		tela.instancia[excluir]();
		assert.equal(store.enviados.length, antes);
		store.responder(evento, { success: true });
		assert.deepEqual(tela.sucessos, ["Item removido com sucesso"]);
	}
});
