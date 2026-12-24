import assert from "node:assert/strict";
import { test } from "node:test";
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

test("a estrutura escolhida na lista é a enviada", async () => {
	const tela = await abrirPlano({ id: 1 }, ESTRUTURAS);
	await new Promise(resolve => setTimeout(resolve));
	document.getElementById("field-name").value = "Plano";
	document.getElementById("field-structure").value = "7";
	assert.equal(tela.enviado().data.structure.id, "7");
});

test("sem escolher, vale a estrutura mostrada", async () => {
	const tela = await abrirPlano({ id: 1 }, ESTRUTURAS.slice(0, 1));
	await new Promise(resolve => setTimeout(resolve));
	document.getElementById("field-name").value = "Plano";
	assert.equal(tela.enviado().data.structure.id, "2");
});
