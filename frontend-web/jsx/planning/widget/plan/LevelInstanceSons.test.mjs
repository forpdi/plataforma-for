import assert from "node:assert/strict";
import { test } from "node:test";
import tipos from "../../enum/AttributeTypes.json" with { type: "json" };
import { abrir } from "../../../../jsx_forrisco/core/util/tela.mjs";

/** O texto gravado por versões anteriores tem separador de milhar. */
test("confirmar o alcançado sem mudar mantém o valor", async () => {
	for (const [value, valueAsNumber, mostrado, enviado] of [["1.000", 1000, "1000", "1000"], ["1.234,5", 1234.5, "1234,5", "1234.5"],
		["0", 0, "0", "0"], [undefined, undefined, "", ""]]) {
		const tela = await abrir("jsx/planning/widget/plan/LevelInstanceSons.jsx", { parentId: 1, users: [], forceUp() {} });
		const structure = tela.store("Structure");
		const level = { name: "Meta", goal: true, attributes: [{ id: 30, type: tipos.NUMBER_FIELD, reachedField: true, visibleInTables: true,
			label: "Alcançado", attributeInstances: [{ value, valueAsNumber, formattedValue: "x" }] }] };
		structure.responder("levelSonsRetrieved", { data: { id: 1, level: { name: "Indicador" }, sons: { total: 1, list: [{ id: 5, name: "Meta 1", level, plan: { id: 2, parent: { id: 1 } } }] } } });
		tela.instancia.editGoal(5, 0);
		assert.equal(tela.instancia.refs.alcancadoEdit.value, mostrado);
		tela.clicarEm(".accepted-budget");
		assert.deepEqual(structure.enviados.pop().data, { id: 5, reached: enviado });
	}
});

/** Como o servidor responde: cada meta tem a própria cópia dos valores de todas, e lê o dela pela posição. */
async function abrirMetas() {
	const tela = await abrir("jsx/planning/widget/plan/LevelInstanceSons.jsx", { parentId: 1, users: [], forceUp() {} });
	const structure = tela.store("Structure");
	const nomes = ["Bia", "Ana", "Caio"];
	const listar = () => structure.responder("levelSonsRetrieved", { data: { id: 1, level: { name: "Indicador" }, sons: { total: 3, list: nomes.map((name, i) => ({
		id: 11 + i, name, closed: false, plan: { id: 2, parent: { id: 1 } }, level: { name: "Meta", goal: true, attributes: [{ id: 30, type: tipos.NUMBER_FIELD,
			reachedField: true, visibleInTables: true, label: "Alcançado", attributeInstances: nomes.map((_, j) => ({ value: "" + (j + 1), valueAsNumber: j + 1, formattedValue: "" + (j + 1) })) }] } })) } } });
	listar();
	const caixas = () => [...tela.elemento.querySelectorAll("td input[type=checkbox]")];
	const linhas = () => [...tela.elemento.querySelectorAll("tr")].slice(1).map(({ textContent }) => textContent.trim());
	return { tela, structure, listar, caixas, linhas };
}

test("excluir as metas marcadas exclui as mesmas depois de ordenar", async () => {
	const { tela, structure, listar, caixas, linhas } = await abrirMetas();
	caixas()[0].click();
	tela.instancia.orderByDefault("name", "desc");
	assert.deepEqual(linhas(), ["Ana2", "Bia1", "Caio3"]);
	assert.deepEqual(caixas().map(({ checked }) => checked), [false, true, false]);
	tela.clicarEm(".delete-all-btn");
	assert.deepEqual(structure.enviados.at(-1).data, { list: [11], total: 1 });

	structure.responder("deletegoals", {});
	listar();
	assert.deepEqual(caixas().map(({ checked }) => checked), [false, false, false]);
	assert.ok(tela.elemento.querySelector(".delete-all-btn").disabled);
	caixas()[2].click();
	listar();
	assert.ok(tela.elemento.querySelector(".delete-all-btn").disabled, "ao mudar de página");
});

test("marcar todas deixa de fora a concluída e a que está em edição", async () => {
	const { tela, structure, caixas } = await abrirMetas();
	tela.instancia.state.model.data.sons.list[2].closed = true;
	tela.instancia.editGoal(12, 1);
	const todas = tela.elemento.querySelector("th input[type=checkbox]");
	todas.click();
	assert.ok(todas.checked);
	todas.click();
	assert.deepEqual(caixas().map(({ checked }) => checked), [false, false]);
	todas.click();
	tela.clicarEm(".delete-all-btn");
	assert.deepEqual(structure.enviados.at(-1).data, { list: [11], total: 1 });
});

test("salvar o alcançado depois de ordenar atualiza a meta editada", async () => {
	const { tela, structure, linhas } = await abrirMetas();
	tela.instancia.editGoal(11, 0);
	tela.instancia.refs.alcancadoEdit.value = "50";
	tela.instancia.orderByDefault("name", "desc");
	assert.equal(tela.instancia.refs.alcancadoEdit.value, "50");
	tela.clicarEm(".accepted-budget");
	assert.deepEqual(structure.enviados.at(-1).data, { id: 11, reached: "50" });
	structure.responder("levelUpdate", { data: { id: 11, progressStatus: 1, level: { attributes: [{ attributeInstances: [{ value: "50", valueAsNumber: 50, formattedValue: "50" }] }] } } });
	assert.deepEqual(linhas(), ["Ana2", "Bia50", "Caio3"]);
});
