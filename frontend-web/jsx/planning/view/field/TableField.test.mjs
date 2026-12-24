import assert from "node:assert/strict";
import { test } from "node:test";
import tipos from "../../enum/AttributeTypes.json" with { type: "json" };
import { abrir } from "../../../../jsx_forrisco/core/util/tela.mjs";

const coluna = (id, label, type) => ({ id, label, type });
const COLUNAS = [coluna(1, "Responsável", tipos.RESPONSIBLE_FIELD), coluna(2, "Quantidade", tipos.NUMBER_FIELD), coluna(3, "Nome", tipos.TEXT_FIELD)];

/** O servidor omite do JSON os valores nulos. */
async function abrirTabela(...valores) {
	const tela = await abrir("jsx/planning/view/field/TableField.jsx", {
		title: "Tabela", index: 0,
		data: { id: 1, tableStructures: COLUNAS, tableInstances: [{ id: 5, tableValues: valores.map((value, i) => ({ value, tableStructure: COLUNAS[i] })) }] }
	});
	tela.store("User").responder("retrieve-user", { data: [{ id: 7, name: "Ana" }], total: 1 });
	tela.celulas = () => [...tela.elemento.querySelectorAll("tbody tr:first-child td[id^=tableValue]")].map(celula => celula.textContent.trim());
	return tela;
}

test("cada valor fica na coluna dele, mesmo sem responsável", async () => {
	assert.deepEqual((await abrirTabela("7", "1.5", "x")).celulas(), ["Ana", "1,5", "x"]);
	for (const semResponsavel of ["", undefined, "99"]) {
		assert.deepEqual((await abrirTabela(semResponsavel, "1.5", "x")).celulas(), ["-", "1,5", "x"]);
	}
});

test("uma linha com valores vazios pode ser vista e editada", async () => {
	const tela = await abrirTabela(undefined, undefined, undefined);
	assert.deepEqual(tela.celulas(), ["-", "", ""]);
	tela.instancia.editTable(5, 0);
	assert.equal(tela.elemento.querySelectorAll("tbody tr:first-child input").length, COLUNAS.length);
});

test("uma opção que saiu da coluna continua escolhida ao editar", async () => {
	const tableStructure = { ...coluna(4, "Situação", tipos.SELECT_FIELD), optionsField: [{ label: "Aberta" }, { label: "Fechada" }] };
	for (const value of ["Suspensa", "Fechada"]) {
		const tela = await abrir("jsx/planning/view/field/TableField.jsx", {
			title: "Tabela", index: 0,
			data: { id: 1, tableStructures: [tableStructure], tableInstances: [{ id: 5, tableValues: [{ value, tableStructure }] }] }
		});
		tela.store("User").responder("retrieve-user", { data: [], total: 0 });
		tela.instancia.editTable(5, 0);
		assert.equal(tela.elemento.querySelector("select[name=edit-tabValue0]").value, value);
	}
});
