import assert from "node:assert/strict";
import { test } from "node:test";
import { abrir } from "../../../core/util/tela.mjs";

const MATRIZ = "[0,0]Alta ;[0,1] Médio;[0,2]Grave;[1,0] Baixa;[1,1]Leve;[1,2] Médio;[2,1] Pequeno;[2,2]Grande ";
const GRAUS = [{ level: "Leve ", color: 4 }, { level: "Médio", color: 2 }, { level: "Grave", color: 0 }];

globalThis.EnvInfo = { company: { id: 1 } };

test("a matriz de uma política antiga, com espaços nos nomes, conta os riscos", async () => {
	const tela = await abrir("jsx_forrisco/dashboard/view/admin/RiskMatrix.jsx", {});
	const politica = { id: 1, nline: 2, ncolumn: 2, matrix: MATRIZ };
	const risco = (probability, impact) => ({ probability, impact, type: "Ameaça", unit: { id: 1 } });
	tela.instancia.componentWillReceiveProps({ plan: { id: 1, policyId: 1 }, units: [],
		risks: [risco("Alta", "Pequeno"), risco("Alta", "Pequeno"), risco("Baixa", "Grande"), risco("Baixa", "Pequeno")] });
	const store = tela.store("Policy");
	store.responder("findpolicy", { success: true, data: politica });
	store.responder("retrieverisklevel_", { data: GRAUS });
	const celulas = [...tela.elemento.querySelectorAll(".icon-link.Cor")].map(celula => celula.textContent + " " + celula.className.split(" ").pop());
	assert.deepEqual(celulas, ["2 Amarelo", "0 Vermelho", "1 Verde", "1 Amarelo"]);
});
