import assert from "node:assert/strict";
import { test } from "node:test";
import moment from "moment";
import { abrir } from "../../../../jsx_forrisco/core/util/tela.mjs";

const COLUNAS = [{ id: 7, label: "Local" }, { id: 8, label: "Custo" }];

async function cronograma(periodicityEnable, scheduleStructures, periodicity) {
	const enviados = [];
	const tela = await abrir("jsx/planning/view/field/ScheduleField.jsx", { title: "Cronograma", newFunc: linha => enviados.push(linha), data: {
		id: 3, periodicityEnable, scheduleStructures, scheduleInstances: [{ id: 5, number: 1, description: "Reunião", periodicity,
			begin: "01/03/2026 00:00:00", end: "02/03/2026 00:00:00",
			scheduleValues: scheduleStructures.map((coluna, i) => ({ id: 20 + i, value: "valor " + i, scheduleStructure: coluna })) }] } }, ["Validation"]);
	return { tela, enviados };
}

test("uma linha com periodicidade e colunas próprias pode ser editada", async () => {
	for (const [periodicidade, colunas] of [[true, COLUNAS], [false, COLUNAS], [true, []], [false, []]]) {
		const { tela, enviados } = await cronograma(periodicidade, colunas, periodicidade ? "Mensal" : undefined);
		tela.instancia.editSchedule(5, 0);
		tela.clicarEm(".accepted-budget");
		const { id, description, begin, end, periodicity, scheduleValues } = enviados[0];
		assert.deepEqual([id, description, begin, end, periodicity], [5, "Reunião", "01/03/2026", "02/03/2026", periodicidade ? "Mensal" : undefined]);
		assert.deepEqual(scheduleValues, colunas.map((coluna, i) => ({ value: "valor " + i, scheduleStructure: { id: coluna.id } })));
	}
});

test("a periodicidade é exigida ao criar e ao editar uma linha", async () => {
	const { tela, enviados } = await cronograma(true, [], "Mensal");
	tela.instancia.editSchedule(5, 0);
	tela.instancia.refs.periodicityEdit.value = "";
	tela.clicarEm(".accepted-budget");
	tela.instancia.cancelNewSchedule();
	tela.instancia.newSchedule();
	tela.instancia.refs.scheduleDescription.value = "Nova";
	tela.instancia.state.initDate = tela.instancia.state.endDate = moment("2026-03-05");
	tela.clicarEm(".accepted-budget");
	assert.equal(enviados.length, 0);
	assert.equal(tela.avisos.length, 2);
	tela.instancia.refs.schedulePeriodicity.value = "Anual";
	tela.clicarEm(".accepted-budget");
	assert.equal(enviados[0].periodicity, "Anual");
});
