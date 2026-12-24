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

/** O servidor devolve os valores do pedido, sem os ids deles. */
const resposta = (linha, mudancas) => ({ data: { number: 1, deleted: false, ...linha, begin: linha.begin + " 00:00:00", end: linha.end + " 00:00:00", ...mudancas } });

test("uma linha recém-salva pode ser editada sem repetir o valor da primeira coluna", async () => {
	const { tela, enviados } = await cronograma(true, COLUNAS, "Mensal");
	const linhas = () => [...tela.elemento.querySelectorAll("tbody tr")].map(linha => [...linha.children].slice(1, 7).map(celula => celula.textContent).join("|"));
	const store = tela.store("Schedule");
	assert.deepEqual(linhas(), ["Reunião|01/03/2026|02/03/2026|Mensal|valor 0|valor 1"]);
	for (const vez of [0, 1]) {
		tela.instancia.editSchedule(5);
		tela.clicarEm(".accepted-budget");
		tela.clicarEm(".accepted-budget");
		assert.equal(enviados.length, vez + 1, "um segundo clique não repete o envio");
		assert.deepEqual(enviados[vez].scheduleValues.map(({ value }) => value), ["valor 0", "valor 1"]);
		store.responder("scheduleUpdated", resposta(enviados[vez]));
	}
	assert.deepEqual(linhas(), ["Reunião|01/03/2026|02/03/2026|Mensal|valor 0|valor 1"]);
	store.responder("scheduleSaved", resposta(enviados[0], { id: 6, scheduleId: 4 }));
	assert.equal(linhas().length, 1, "a linha de outro cronograma não entra neste");
	store.responder("scheduleSaved", resposta(enviados[0], { id: 6 }));
	tela.instancia.deleteSchedule(5);
	store.responder("scheduleDeleted", resposta(enviados[0], { deleted: true }));
	assert.deepEqual(tela.instancia.state.schedule.scheduleInstances.map(({ id }) => id), [6]);
});

test("os valores de uma coluna excluída não aparecem nem são enviados", async () => {
	const { tela, enviados } = await cronograma(false, COLUNAS);
	tela.instancia.state.schedule.scheduleInstances[0].scheduleValues.unshift({ id: 1, value: "velho", scheduleStructure: { id: 6 } });
	tela.instancia.editSchedule(5);
	tela.clicarEm(".accepted-budget");
	assert.deepEqual(enviados[0].scheduleValues.map(({ value }) => value), ["valor 0", "valor 1"]);
});

test("uma data cancelada não volta, e uma recusa mantém a linha aberta", async () => {
	const { tela, enviados } = await cronograma(false, []);
	tela.instancia.editSchedule(5);
	tela.instancia.onChangeInit(moment("2026-02-15"));
	tela.instancia.cancelNewSchedule();
	tela.instancia.editSchedule(5);
	tela.clicarEm(".accepted-budget");
	assert.equal(enviados[0].begin, "01/03/2026");
	tela.store("Schedule").responder("scheduleUpdated", { responseText: "x", responseJSON: { message: "Sem conexão" } });
	assert.deepEqual(tela.avisos, ["Sem conexão"]);
	assert.ok(tela.instancia.refs.descriptionEdit);
	tela.store("Schedule").responder("scheduleUpdated", { responseText: "x" });
	assert.equal(tela.avisos.length, 1, "a recusa do pedido de outro cronograma não é avisada aqui");
});

test("a periodicidade é exigida ao criar e ao editar uma linha", async () => {
	const { tela, enviados } = await cronograma(true, [], "Mensal");
	tela.instancia.editSchedule(5, 0);
	tela.instancia.refs.periodicityEdit.value = "";
	tela.clicarEm(".accepted-budget");
	tela.instancia.cancelNewSchedule();
	tela.instancia.editSchedule(5);
	tela.instancia.newSchedule();
	assert.equal(tela.instancia.refs.descriptionEdit, undefined, "uma linha aberta por vez");
	tela.instancia.refs.scheduleDescription.value = "Nova";
	tela.instancia.state.initDate = tela.instancia.state.endDate = moment("2026-03-05");
	tela.clicarEm(".accepted-budget");
	assert.equal(enviados.length, 0);
	assert.equal(tela.avisos.length, 2);
	tela.instancia.refs.schedulePeriodicity.value = "Anual";
	tela.clicarEm(".accepted-budget");
	assert.equal(enviados[0].periodicity, "Anual");
});
