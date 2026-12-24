import assert from "node:assert/strict";
import { test } from "node:test";
import { abrir } from "../../../core/util/tela.mjs";

const TELAS = [["Monitor", "monitorListed", { report: "Relato", impact: "Baixo", probability: "Baixa" }],
	["Incident", "incidentListed", { description: "Descrição", action: "Ação", type: 1 }]];

async function abrirLista(nome, evento, dados) {
	const tela = await abrir("jsx_forrisco/planning/view/risk/" + nome + ".jsx", { risk: { id: 1 } }, ["VerticalInput"]);
	tela.store("User").responder("retrieve-user", { data: [{ id: 7, name: "Ana" }] });
	tela.store("Risk").responder(evento, { data: [{ id: 5, user: { id: 7, name: "Ana" }, begin: "05/01/2026 10:30:00", ...dados }], total: 1 });
	return tela;
}

test("um registro novo não herda a data do que foi editado antes", async () => {
	for (const [nome, evento, dados] of TELAS) {
		const tela = await abrirLista(nome, evento, dados);
		tela.instancia.enableUpdateMode(0);
		tela.instancia["update" + nome]();
		const { data } = tela.store("Risk").enviados.at(-1);
		assert.ok(data[nome.toLowerCase()].begin.startsWith("05/01/2026 10:30"));
		tela.store("Risk").responder(evento, { data: [], total: 0 });
		tela.instancia.insertNewRow();
		const quantos = tela.store("Risk").enviados.length;
		tela.instancia["new" + nome]();
		assert.equal(tela.store("Risk").enviados.length, quantos, nome + ": sem data, não envia");
		assert.equal(tela.avisos.length, 1);
	}
});

test("um incidente pode ser editado de novo depois de cancelar", async () => {
	const tela = await abrirLista(...TELAS[1]);
	for (const vez of [1, 2]) {
		tela.instancia.enableUpdateMode(0);
		assert.equal(tela.instancia.state.incident.type, 1, "vez " + vez);
		tela.clicarEm(".mdi-close");
	}
	assert.equal(tela.instancia.state.data[0].type, "Ameaça");
});
