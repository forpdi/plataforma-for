import assert from "node:assert/strict";
import { test } from "node:test";
import { abrir } from "../../../../jsx_forrisco/core/util/tela.mjs";

const abrirLista = campo => abrir("jsx/core/widget/form/VerticalInput.jsx", { fieldDef: { name: "campo", type: "select", ...campo } });
const lista = async campo => (await abrirLista(campo)).elemento.querySelector("select");
const PESSOAS = { valueField: "id", displayField: "name", options: [{ id: 1, name: "Ana" }, { id: 2, name: "Bia" }] };

test("com keepValue, a lista mostra o valor gravado que não está mais entre as opções", async () => {
	const select = await lista({ ...PESSOAS, value: 7, keepValue: true });
	assert.equal(select.value, "7");
	assert.equal(select.selectedOptions[0].textContent, "label.valueNotInList");
	assert.equal(select.selectedOptions[0].disabled, false);
});

test("sem keepValue, o valor que saiu da lista precisa ser escolhido de novo", async () => {
	const select = await lista({ value: "Alto", valueField: "label", displayField: "label", placeholder: "Selecione", options: [{ label: "Crítico" }] });
	assert.equal(select.value, "");
	assert.equal(select.options.length, 2);
});

test("nas listas de nomes, a posição das outras opções não muda", async () => {
	const select = await lista({ value: "Maria", keepValue: true, renderDisplay: nome => nome, options: ["Ana", "Bia"] });
	assert.deepEqual([...select.options].map(opcao => opcao.textContent), ["Ana", "Bia", "Maria"]);
	assert.equal(select.value, "Maria");
	assert.equal(select.selectedOptions[0].disabled, true);
	assert.equal((await lista({ currValue: "Bia", keepValue: true, renderDisplay: nome => nome, options: ["Ana", "Bia"] })).selectedIndex, 1);
});

test("sem valor gravado, nada é acrescentado", async () => {
	for (const value of [null, undefined, ""]) {
		assert.equal((await lista({ ...PESSOAS, value, keepValue: true })).options.length, 2);
	}
});
