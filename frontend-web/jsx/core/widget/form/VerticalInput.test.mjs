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

test("as opções podem chegar depois da tela", async () => {
	for (const [value, options, esperado] of [[2, PESSOAS.options, "2"], ["Bia", ["Ana", "Bia"], "Bia"]]) {
		const campo = { ...(value === 2 ? PESSOAS : { renderDisplay: nome => nome }), name: "campo", type: "select", value, keepValue: true, options: [] };
		const tela = await abrir("jsx/core/widget/form/VerticalInput.jsx", { fieldDef: campo });
		campo.options = options;
		tela.instancia.forceUpdate();
		const select = tela.elemento.querySelector("select");
		assert.equal(select.value, esperado);
		assert.equal(select.options.length, 2);
		select.selectedIndex = 0;
		tela.instancia.forceUpdate();
		assert.equal(select.selectedIndex, 0, "a escolha da pessoa não é desfeita");
	}
});
