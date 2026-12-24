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

test("uma linha com data pode ser editada, e só muda na tela quando é aceita", async () => {
	const colunas = [coluna(1, "Data", tipos.DATE_FIELD), coluna(2, "Descrição", tipos.TEXT_FIELD)];
	const enviados = [];
	const tela = await abrir("jsx/planning/view/field/TableField.jsx", { title: "Tabela", index: 0, newFunc: linha => enviados.push(linha),
		data: { id: 1, tableStructures: colunas, tableInstances: [{ id: 5, tableValues: ["05/01/2026", "Primeira"].map((value, i) => ({ value, tableStructure: colunas[i] })) }] }
	}, ["AttributeInput", "Validation"]);
	tela.store("User").responder("retrieve-user", { data: [], total: 0 });
	tela.instancia.editTable(5);
	const campo = nome => tela.instancia.refs["edit-tabValue" + nome];
	campo(1).refs["field-Descrição"].value = "  ";
	tela.clicarEm(".accepted-budget");
	assert.equal(tela.avisos.length, 1);
	assert.equal(tela.instancia.state.tableFields.tableInstances[0].tableValues[1].value, "Primeira");
	campo(1).refs["field-Descrição"].value = "Segunda";
	tela.clicarEm(".accepted-budget");
	assert.deepEqual(enviados[0].tableValues.map(({ value }) => value), ["05/01/2026", "Segunda"]);
	tela.clicarEm(".accepted-budget");
	assert.equal(enviados.length, 1, "um segundo clique não repete o envio");
	tela.store("TableFields").responder("tableUpdated", resposta(enviados[0]));
	assert.equal(tela.avisos.length, 1);
	tela.instancia.editTable(5);
	tela.instancia.onChangeDateField("edit-tabValue0", { format: () => "07/02/2026" });
	tela.store("User").responder("retrieve-user", { data: [], total: 0 }); // redesenha a tabela
	tela.clicarEm(".accepted-budget");
	assert.deepEqual(enviados[1].tableValues.map(({ value }) => value), ["07/02/2026", "Segunda"]);
	tela.store("TableFields").responder("tableUpdated", { responseText: "x", responseJSON: { message: "Sem conexão" } });
	assert.equal(tela.avisos.at(-1), "Sem conexão");
	assert.ok(campo(0), "a recusa mantém a linha aberta");
	tela.instancia.onChangeDateField("edit-tabValue0", null);
	assert.equal(document.getElementById("field-Data").value, "", "a data pode ser apagada");
});

/** O servidor devolve os valores do pedido, sem os ids deles. */
const resposta = ({ id, tableFieldsId, tableValues }, mudancas) => ({ data: { id, tableFieldsId, deleted: false,
	tableValues: tableValues.map(({ value, tableStructure }) => ({ value, tableStructure: { id: tableStructure.id, type: tableStructure.type } })), ...mudancas } });

async function abrirLinhas(colunas, ...linhas) {
	const enviados = [];
	const tela = await abrir("jsx/planning/view/field/TableField.jsx", { title: "Tabela", index: 0, newFunc: linha => enviados.push(linha),
		data: { id: 1, tableStructures: colunas, tableInstances: linhas.map(([id, ...tableValues]) => ({ id, tableValues })) }
	}, ["AttributeInput", "Validation"]);
	tela.store("User").responder("retrieve-user", { data: [], total: 0 });
	tela.linhas = () => [...tela.elemento.querySelectorAll("tbody tr")].map(linha =>
		[...linha.querySelectorAll("td[id^=tableValue]")].map(celula => celula.textContent.trim()).join("|"));
	return { tela, enviados };
}

test("cada linha é trocada pela resposta dela, mesmo depois de uma exclusão", async () => {
	const nome = coluna(1, "Nome", tipos.TEXT_FIELD);
	const { tela, enviados } = await abrirLinhas([nome], ...[5, 6, 7].map(id => [id, { value: "linha " + id, tableStructure: nome }]));
	const store = tela.store("TableFields");
	tela.instancia.deleteTable(5);
	store.responder("tableDeleted", { data: { id: 5, tableFieldsId: 1, deleted: true } });
	assert.deepEqual(tela.linhas(), ["linha 6", "linha 7"]);
	tela.instancia.editTable(7);
	tela.instancia.refs["edit-tabValue0"].refs["field-Nome"].value = "nova 7";
	tela.clicarEm(".accepted-budget");
	store.responder("tableUpdated", resposta(enviados[0]));
	assert.deepEqual(tela.linhas(), ["linha 6", "nova 7"]);
	store.responder("tableSaved", resposta({ ...enviados[0], id: 8 }, { tableFieldsId: 2 }));
	assert.deepEqual(tela.linhas(), ["linha 6", "nova 7"], "a linha de outra tabela não entra nesta");
	store.responder("tableSaved", resposta({ ...enviados[0], id: 8 }));
	assert.deepEqual(tela.linhas(), ["linha 6", "nova 7", "nova 7"]);
});

test("os valores de uma coluna excluída não deslocam os das outras", async () => {
	const [excluida, nome, cidade] = [coluna(1, "Antiga", tipos.TEXT_FIELD), coluna(2, "Nome", tipos.TEXT_FIELD), coluna(3, "Cidade", tipos.TEXT_FIELD)];
	const { tela, enviados } = await abrirLinhas([nome, cidade], [5, { value: "velho", tableStructure: excluida },
		{ value: "Lavras", tableStructure: cidade }, { value: "Ana", tableStructure: nome }]);
	assert.deepEqual(tela.linhas(), ["Ana|Lavras"]);
	tela.instancia.editTable(5);
	tela.clicarEm(".accepted-budget");
	assert.deepEqual(enviados[0].tableValues.map(({ value, tableStructure }) => [tableStructure.id, value]), [[2, "Ana"], [3, "Lavras"]]);
});

test("uma linha nova avisa da opção em branco e soma o total", async () => {
	const situacao = { ...coluna(1, "Situação", tipos.SELECT_FIELD), optionsField: [{ label: "Aberta" }] };
	const colunas = [situacao, { ...coluna(2, "Custo", tipos.NUMBER_FIELD), isInTotal: true }, coluna(3, "Total", tipos.TOTAL_FIELD)];
	const { tela, enviados } = await abrirLinhas(colunas);
	const salvar = () => {
		tela.instancia.refs.tabValue1.refs["field-Custo"].value = "1,5";
		tela.instancia.onTotalChange();
		tela.clicarEm(".accepted-budget");
	};
	tela.instancia.newTable();
	salvar();
	assert.deepEqual([tela.avisos.length, enviados.length], [1, 0]);
	tela.instancia.refs.tabValue0.value = "Aberta";
	salvar();
	assert.deepEqual(enviados[0].tableValues.map(({ value }) => value), ["Aberta", "1,5", "1.5"]);
});

test("trocar de linha em edição mostra e envia os valores da nova linha", async () => {
	const situacao = { ...coluna(2, "Situação", tipos.SELECT_FIELD), optionsField: [{ label: "Aberta" }, { label: "Fechada" }] };
	const colunas = [coluna(1, "Nome", tipos.TEXT_FIELD), situacao];
	const linha = (id, ...valores) => [id, ...valores.map((value, i) => ({ value, tableStructure: colunas[i] }))];
	const { tela, enviados } = await abrirLinhas(colunas, linha(5, "Primeira", "Aberta"), linha(6, "Segunda", "Fechada"));
	tela.clicarEm("[id=edit-table-button-5]");
	tela.instancia.refs["edit-tabValue0"].refs["field-Nome"].value = "mudou de ideia";
	tela.clicarEm("[id=edit-table-button-6]");
	assert.equal(tela.linhas()[0], "Primeira|Aberta");
	tela.clicarEm(".accepted-budget");
	assert.deepEqual([enviados[0].id, ...enviados[0].tableValues.map(({ value }) => value)], [6, "Segunda", "Fechada"]);
});

test("uma pessoa em branco não vira a primeira da lista", async () => {
	const pessoa = coluna(1, "Responsável", tipos.RESPONSIBLE_FIELD);
	for (const value of [undefined, ""]) {
		const { tela, enviados } = await abrirLinhas([pessoa], [5, { value, tableStructure: pessoa }]);
		tela.store("User").responder("retrieve-user", { data: [{ id: 7, name: "Ana" }], total: 1 });
		tela.instancia.editTable(5);
		tela.clicarEm(".accepted-budget");
		assert.equal(enviados[0].tableValues[0].value, "");
	}
});
