import assert from "node:assert/strict";
import { test } from "node:test";
import { abrir } from "../../../../jsx_forrisco/core/util/tela.mjs";

const lista = async (campo) => (await abrir("jsx/core/widget/form/VerticalInput.jsx", {
	fieldDef: { name: "campo", type: "select", ...campo }
})).elemento.querySelector("select");

test("a lista mostra o valor gravado que não está mais entre as opções", async () => {
	const select = await lista({ value: 7, valueField: "id", displayField: "name", options: [{ id: 1, name: "Primeira" }] });
	assert.equal(select.value, "7");
	assert.equal(select.selectedOptions[0].textContent, "label.valueNotInList");
	assert.equal(select.selectedOptions[0].disabled, false);
});

test("nas listas de nomes, a posição das outras opções não muda", async () => {
	const select = await lista({ value: "Maria", renderDisplay: nome => nome, options: ["Ana", "Bia"] });
	assert.deepEqual([...select.options].map(opcao => opcao.textContent), ["Ana", "Bia", "Maria"]);
	assert.equal(select.value, "Maria");
	assert.equal(select.selectedOptions[0].disabled, true);
	assert.equal((await lista({ currValue: "Bia", renderDisplay: nome => nome, options: ["Ana", "Bia"] })).selectedIndex, 1);
});

test("sem valor gravado, nada é acrescentado", async () => {
	for (const value of [null, undefined, ""]) {
		assert.equal((await lista({ value, valueField: "id", displayField: "name", options: [{ id: 1, name: "Primeira" }] })).options.length, 1);
	}
});
