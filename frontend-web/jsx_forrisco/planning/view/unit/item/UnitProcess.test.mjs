import assert from "node:assert/strict";
import { test } from "node:test";
import { abrir } from "../../../../core/util/tela.mjs";

const UNIDADES = [{ id: 1, name: "Reitoria" }, { id: 2, name: "Biblioteca" }];

async function abrirProcessos() {
	const tela = await abrir("jsx_forrisco/planning/view/unit/item/UnitProcess.jsx", { unitId: 1, planRiskId: 1 }, ["VerticalInput"]);
	tela.store("Unit").responder("allunitsbyplan", { data: UNIDADES });
	tela.store("Process").responder("processListedByUnit", { total: 2, data: ["Compras", "Obras"].map((name, i) =>
		({ id: 10 + i, name, objective: "Objetivo", unitCreator: UNIDADES[0], relatedUnits: [] })) });
	return tela;
}
const excluir = (tela, nome) => tela.instancia.state.processes.find(({ name }) => name === nome).tools.props.children[1].props.onClick();

test("excluir um processo pergunta antes e exclui o escolhido, com outra linha aberta", async () => {
	const tela = await abrirProcessos();
	const store = tela.store("Process");
	tela.instancia.insertNewRow();
	excluir(tela, "Obras");
	assert.deepEqual(tela.perguntas, ["Você tem certeza que deseja excluir o processo Obras?"]);
	assert.deepEqual(store.enviados.at(-1), { action: "ACTION_DELETE", data: { processId: 11 } });
	const antes = store.enviados.length;
	tela.negar();
	excluir(tela, "Compras");
	assert.equal(store.enviados.length, antes);
});

test("um processo novo leva as unidades relacionadas escolhidas", async () => {
	const tela = await abrirProcessos();
	tela.instancia.insertNewRow();
	const escolha = tela.instancia.state.processes[0].relatedUnits[0].name.props.children;
	escolha.props.onChange([escolha.props.options[0]]);
	tela.instancia.nameChangeHandler({ target: { value: "Frota" } });
	tela.instancia.objectiveChangeHandler({ target: { value: "Cuidar da frota" } });
	tela.instancia.newProcess();
	const { process } = tela.store("Process").enviados.at(-1).data;
	assert.deepEqual(process.relatedUnits, [UNIDADES[1]]);
});
