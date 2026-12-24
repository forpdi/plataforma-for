import assert from "node:assert/strict";
import { createRequire } from "node:module";
import { test } from "node:test";
import { abrir } from "../../../core/util/tela.mjs";

const { Simulate } = createRequire(import.meta.url)("react-dom/test-utils");
const PESSOAS = [{ id: 7, name: "Ana" }, { id: 8, name: "Bia" }];
const ACOES = [[1, false], [2, true], [3, false]].map(([id, accomplished]) => ({ id, action: "Ação " + id, accomplished, user: PESSOAS[id % 2] }));

async function abrirLista() {
	const tela = await abrir("jsx_forrisco/planning/view/risk/PreventiveActions.jsx", { risk: { id: 1 }, visualization: true }, ["VerticalInput"]);
	tela.store("User").responder("retrieve-user", { data: PESSOAS });
	tela.listar = () => tela.store("Risk").responder("preventiveActionsListed", { data: ACOES.map(acao => ({ ...acao })), total: 3 });
	tela.listar();
	tela.enviado = () => {
		const { action } = tela.store("Risk").enviados.at(-1).data;
		return [action.id, action.action, action.accomplished, action.user.name];
	};
	tela.realizada = nome => {
		const linha = [...tela.elemento.querySelectorAll(".rt-tr")].find(({ textContent }) => textContent.includes(nome));
		return [...linha.querySelectorAll("input[type=radio]")].find(({ checked }) => checked).value;
	};
	tela.lapis = posicao => Simulate.click(tela.elemento.querySelectorAll(".mdi-pencil")[posicao].parentNode);
	return tela;
}
const campo = nome => document.getElementsByName("new-preventive-action-" + nome);
const marcar = radio => {
	radio.checked = true;
	Simulate.click(radio);
};

test("o motivo de uma recusa do servidor é mostrado", async () => {
	const tela = await abrirLista();
	tela.store("Risk").responder("preventiveActionCreated", { msg: "Há um campo obrigatório em branco." });
	tela.store("Risk").responder("preventiveActionUpdated", { msg: "Há um campo obrigatório em branco." });
	tela.store("Risk").responder("preventiveActionUpdated", {});
	assert.deepEqual(tela.avisos, ["Há um campo obrigatório em branco.", "Há um campo obrigatório em branco.", "Erro ao atualizar ação de prevenção."]);
});

test("marcar uma ação como realizada muda só ela", async () => {
	const tela = await abrirLista();
	assert.deepEqual(["Ação 1", "Ação 2", "Ação 3"].map(tela.realizada), ["false", "true", "false"]);
	marcar(campo("accomplishment3")[0]);
	assert.deepEqual(tela.enviado(), [3, "Ação 3", true, "Bia"]);
	tela.store("Risk").responder("preventiveActionUpdated", { msg: "Sem conexão" });
	assert.equal(tela.realizada("Ação 3"), "false", "uma recusa volta ao que está gravado");
	tela.instancia.insertNewRow();
	assert.equal(tela.elemento.querySelectorAll("input[type=radio]").length, 2, "com um formulário aberto, só ele muda");
	tela.instancia.cancel();
	assert.deepEqual(["Ação 1", "Ação 2", "Ação 3"].map(tela.realizada), ["false", "true", "false"]);
});

test("a edição mostra e envia os valores da ação, inclusive se ela foi realizada", async () => {
	const tela = await abrirLista();
	tela.lapis(1);
	assert.deepEqual([campo("action")[0].value, campo("user")[0].value, [...campo("accomplishment")].map(({ checked }) => checked)], ["Ação 2", "Ana", [true, false]]);
	tela.clicarEm(".mdi-check");
	assert.deepEqual(tela.enviado(), [2, "Ação 2", true, "Ana"]);
	marcar(campo("accomplishment")[1]);
	tela.clicarEm(".mdi-check");
	assert.deepEqual(tela.enviado(), [2, "Ação 2", false, "Ana"]);
	tela.instancia.cancel();
	tela.lapis(2);
	assert.equal(campo("action")[0].value, "Ação 3");
	tela.clicarEm(".mdi-check");
	assert.deepEqual(tela.enviado(), [3, "Ação 3", false, "Bia"]);
});

test("uma ação nova não herda a anterior", async () => {
	const tela = await abrirLista();
	tela.lapis(1);
	tela.instancia.cancel();
	tela.instancia.insertNewRow();
	assert.equal(campo("action")[0].value, "");
	tela.clicarEm(".mdi-check");
	assert.deepEqual(tela.enviado(), [undefined, undefined, false, "Ana"]);
});
