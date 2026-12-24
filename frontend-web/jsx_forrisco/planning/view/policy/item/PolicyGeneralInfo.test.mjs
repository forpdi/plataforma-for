import assert from "node:assert/strict";
import { test } from "node:test";
import { abrir } from "../../../../core/util/tela.mjs";

test("a matriz de uma política antiga, com espaços nos nomes, mostra a cor de cada grau", async () => {
	const tela = await abrir("jsx_forrisco/planning/view/policy/item/PolicyGeneralInfo.jsx", { params: { policyId: 1 }, location: { pathname: "/x" } });
	const store = tela.store("Policy");
	store.responder("findpolicy", { data: { id: 1, name: "Política", nline: 1, ncolumn: 2, matrix: "[0,0]Alta ;[0,1] Leve;[0,2]Grave ;[1,1]Pequeno;[1,2] Grande" } });
	store.responder("retrieverisklevel", { data: [{ level: "Leve ", color: 4 }, { level: "Grave", color: 2 }] });
	const celulas = [...tela.elemento.querySelectorAll(".Cor")].map(celula => celula.textContent + " " + celula.className.split(" ").pop());
	assert.deepEqual(celulas, ["Leve Verde", "Grave Amarelo"]);
});

test("excluir a política depende da confirmação", async () => {
	const tela = await abrir("jsx_forrisco/planning/view/policy/item/PolicyGeneralInfo.jsx", { params: { policyId: 1 }, location: { pathname: "/x" } });
	const store = tela.store("Policy");
	store.responder("findpolicy", { data: { id: 1, name: "Política", nline: 1, ncolumn: 1, matrix: "[0,0]Alta" } });
	const antes = store.enviados.length;
	tela.negar();
	tela.instancia.deletePolicy();
	assert.deepEqual([tela.perguntas.length, store.enviados.length], [1, antes]);
});
