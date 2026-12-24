import assert from "node:assert/strict";
import { test } from "node:test";
import moment from "moment";
import { abrir } from "../../../../jsx_forrisco/core/util/tela.mjs";

const registro = dados => ({ id: dados.id, attributes: dados, get: nome => dados[nome], set: mudancas => Object.assign(dados, mudancas) });
const PDI = { id: 1, begin: "01/01/2026 00:00:00", end: "31/12/2028 00:00:00" };
const ESTRUTURAS = [{ id: 2, name: "FORPLAD" }, { id: 7, name: "Própria" }].map(registro);

async function abrirPlano(params, estruturas) {
	const tela = await abrir("jsx/planning/view/plan/PlanRegister.jsx", { location: { pathname: "/x" }, params },
		["AttributeForm", "AttributeInput", "Validation"]);
	tela.instancia.context.planMacro.get = nome => PDI[nome];
	tela.store("Structure").responder("find", { models: estruturas });
	tela.enviado = () => {
		tela.enviar();
		return tela.store("Plan").enviados.at(-1);
	};
	return tela;
}

test("um plano de metas é criado com a estrutura mostrada e as datas escolhidas", async () => {
	const tela = await abrirPlano({ id: 1 }, ESTRUTURAS.slice(0, 1));
	await new Promise(resolve => setTimeout(resolve));
	document.getElementById("field-name").value = "Plano";
	assert.deepEqual([tela.enviado()].map(({ action, data }) => [action, data.structure.id, data.begin, data.end]),
		[["ACTION_CREATE", "2", "1/1/2026", "31/12/2028"]], "sem mexer nas datas nem na estrutura");
	tela.instancia.onChangeBegin(moment("2026-02-05"));
	tela.instancia.onChangeEnd(moment("2027-03-10"));
	assert.equal(document.getElementById("field-begin").value, "05/02/2026");
	const { data } = tela.enviado();
	assert.deepEqual([data.name, data.begin, data.end], ["Plano", "5/2/2026", "10/3/2027"]);
	const quantos = tela.store("Plan").enviados.length;
	tela.instancia.onChangeEnd(null);
	tela.enviar();
	assert.equal(tela.store("Plan").enviados.length, quantos, "uma data apagada é recusada, e não trocada pela anterior");
});

test("a estrutura escolhida na lista é a enviada", async () => {
	const tela = await abrirPlano({ id: 1 }, ESTRUTURAS);
	await new Promise(resolve => setTimeout(resolve));
	document.getElementById("field-name").value = "Plano";
	document.getElementById("field-structure").value = "7";
	assert.equal(tela.enviado().data.structure.id, "7");
});

test("a edição salva as datas novas, e desistir volta às gravadas", async () => {
	const tela = await abrirPlano({ id: 1, subplanId: 5 }, ESTRUTURAS);
	tela.store("Plan").responder("retrieve", registro({ id: 5, name: "Plano", description: "d", begin: "01/02/2026 00:00:00", end: "01/12/2026 00:00:00",
		parent: { id: 1 }, structure: { id: 7, name: "Própria" } }));
	tela.instancia.changeVizualization();
	tela.instancia.onChangeEnd(moment("2027-06-30"));
	const { action, data } = tela.enviado();
	assert.deepEqual([action, data.id, data.beginDate, data.endDate], ["ACTION_CUSTOM_UPDATE", 5, "1/2/2026", "30/6/2027"]);
	tela.store("Plan").responder("planUpdated", { responseJSON: { message: "Sem conexão" } });
	assert.deepEqual(tela.avisos, ["Sem conexão"]);
	assert.equal(tela.instancia.state.model.get("end"), "01/12/2026 00:00:00", "uma recusa não muda o que está gravado");
	assert.equal(document.getElementById("field-end").value, "30/06/2027", "e o formulário continua preenchido");
	tela.store("Plan").responder("planUpdated", { data: { name: "Plano", begin: "01/02/2026 00:00:00", end: "30/06/2027 00:00:00",
		structure: { id: 7, name: "Própria" } } });
	tela.instancia.changeVizualization();
	tela.instancia.onChangeEnd(moment("2028-01-01"));
	tela.instancia.onCancel();
	tela.instancia.changeVizualization();
	assert.equal(document.getElementById("field-end").value, "30/06/2027");
});
