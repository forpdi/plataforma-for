import assert from "node:assert/strict";
import { test } from "node:test";
import { abrir } from "../../../core/util/tela.mjs";

test("o motivo de uma recusa do servidor é mostrado", async () => {
	const tela = await abrir("jsx_forrisco/planning/view/risk/PreventiveActions.jsx", { risk: { id: 1 } });
	tela.store("Risk").responder("preventiveActionCreated", { msg: "Há um campo obrigatório em branco." });
	tela.store("Risk").responder("preventiveActionUpdated", { msg: "Há um campo obrigatório em branco." });
	tela.store("Risk").responder("preventiveActionUpdated", {});
	assert.deepEqual(tela.avisos, ["Há um campo obrigatório em branco.", "Há um campo obrigatório em branco.", "Erro ao atualizar ação de prevenção."]);
});
