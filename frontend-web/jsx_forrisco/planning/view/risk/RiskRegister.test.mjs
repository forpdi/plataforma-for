import assert from "node:assert/strict";
import { test } from "node:test";
import { abrir } from "../../../core/util/tela.mjs";

const PROCESSOS = [{ id: 1, name: "Matrícula" }, { id: 2, name: "Compras" }, { id: 3, name: "Compras" }];
const OBJETIVOS = [{ id: 7, name: "Expandir" }];
const lista = itens => ({ list: itens, total: itens.length });

async function editar(mudancas) {
	const risk = { id: 5, name: "Evasão", code: "R1", impact: "Alto", probability: "Baixa", periodicity: "Mensal", reason: "causa", result: "efeito",
		type: "Ameaça", tipology: "Risco legal", unit: { id: 3 }, user: { id: 9, name: "Ana" }, riskLevel: { level: "Leve" }, begin: "01/01/2026",
		risk_pdi: false, risk_obj_process: false, risk_act_process: false, activities: lista([]), strategies: lista([]), processes: lista([]), ...mudancas };
	const propriedades = { risk, location: { pathname: "/x" }, route: { path: "info" }, params: { riskId: 5, unitId: 3, planRiskId: 1 }, visualization: false, onChange() {} };
	const tela = await abrir("jsx_forrisco/planning/view/risk/RiskRegister.jsx", propriedades,
		["AttributeForm", "AttributeInput", "HorizontalInput", "ListAttributeForm", "ListAttributeInput", "MultiSelect", "SelectMultiField"]);
	tela.instancia.context.planRisk.attributes.policy = { id: 1, probability: "[Baixa][Alta]", impact: "[Baixo][Alto]", nline: 2, ncolumn: 2 };
	tela.instancia.componentWillReceiveProps(propriedades);
	tela.store("User").responder("retrieve-user", { data: [{ id: 9, name: "Ana", user: { id: 9, name: "Ana" } }] });
	tela.store("Process").responder("listProcessByPlan", { data: PROCESSOS });
	tela.store("Structure").responder("companyobjectivesretrivied", { data: OBJETIVOS });
	tela.instancia.submitWrapper();
	const envio = tela.store("Risk").enviados.pop();
	return { dados: envio && envio.data, avisos: tela.avisos, tela };
}

test("cada atividade continua no próprio processo, mesmo com nomes repetidos", async () => {
	const atividades = [3, 1, 2].map(id => ({ name: "Atividade " + id, process: PROCESSOS[id - 1] }));
	const { dados, avisos } = await editar({ risk_act_process: true, activities: lista(atividades) });
	assert.deepEqual(avisos, []);
	assert.deepEqual(dados.activities.list.map(({ name, process }) => [name, process.id]), [["Atividade 3", 3], ["Atividade 1", 1], ["Atividade 2", 2]]);
});

test("um risco pode ter só o objetivo do PDI, e ele é exigido", async () => {
	const objetivo = { name: "Expandir", structure: { id: 7, name: "Expandir" } };
	const processo = { name: "Compras", process: { id: 2, name: "Compras" } };
	const { dados, avisos } = await editar({ risk_pdi: true, strategies: lista([objetivo]) });
	assert.deepEqual(avisos, []);
	assert.deepEqual(dados.strategies.list.map(({ structure }) => structure.id), [7]);
	assert.equal((await editar({ risk_pdi: true, risk_obj_process: true, processes: lista([processo]) })).dados, undefined);
});

test("uma atividade acrescentada depois de excluir outra começa em branco", async () => {
	const atividades = [1, 2, 3].map(id => ({ name: "Atividade " + id, process: PROCESSOS[id - 1] }));
	const { tela } = await editar({ risk_act_process: true, activities: lista(atividades) });
	const nomes = () => [...tela.elemento.querySelectorAll("input[id^=field-activity_]")].map(campo => campo.value);
	tela.clicarEm(".mdi-delete"); // o da segunda linha: a primeira não tem
	assert.deepEqual(nomes(), ["Atividade 1", "Atividade 3"]);
	tela.instancia.addActivity();
	assert.deepEqual(nomes(), ["Atividade 1", "Atividade 3", ""]);
});

test("passar de um risco para outro com a edição aberta mantém os vínculos do segundo", async () => {
	const { tela } = await editar({});
	const vinculado = { ...tela.instancia.props.risk, id: 6, risk_pdi: true, risk_obj_process: true, risk_act_process: true,
		strategies: lista([{ name: "Expandir", structure: { id: 7, name: "Expandir" } }]),
		processes: lista([{ name: "Compras", process: { id: 2, name: "Compras" } }]),
		activities: lista([{ name: "Atividade", process: PROCESSOS[0] }]) };
	tela.receber({ risk: vinculado });
	tela.store("User").responder("retrieve-user", { data: [{ id: 9, name: "Ana", user: { id: 9, name: "Ana" } }] });
	assert.deepEqual([tela.instancia.state.risk_pdi, tela.instancia.state.risk_obj_process, tela.instancia.state.risk_act_process], [true, true, true]);
});
