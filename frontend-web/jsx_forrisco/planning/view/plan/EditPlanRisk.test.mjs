import assert from "node:assert/strict";
import { test } from "node:test";
import { abrir } from "../../../core/util/tela.mjs";

const DO_PLANO = { id: 2, name: "Do plano" };

/** Abre a edição de um plano ligado à política 2 e a envia, com as políticas que a lista oferece. */
async function enviar(politicas, escolher = () => {}) {
	const tela = await abrir("jsx_forrisco/planning/view/plan/EditPlanRisk.jsx", {
		location: { pathname: "/x" }, params: { planRiskId: 9 }
	}, ["VerticalInput"]);
	tela.store("Policy").responder("unarchivedpolicylisted", { data: politicas });
	tela.store("PlanRisk").responder("retrivedplanrisk", { attributes: { id: 9, name: "Plano", description: "", policy: DO_PLANO } });
	escolher(tela.elemento.querySelector("select[name=linkedPolicy]"));
	tela.enviar();
	return tela.store("PlanRisk").enviados.pop().data.planRisk;
}

test("salvar sem mexer na lista mantém a política do plano", async () => {
	const enviado = await enviar([{ id: 1, name: "Primeira" }, DO_PLANO, { id: 3, name: "Terceira" }]);
	assert.equal(enviado.name, "Plano");
	assert.equal(enviado.policy.id, "2");
});

test("a política do plano aparece mesmo que não esteja na lista", async () => {
	assert.equal((await enviar([{ id: 1, name: "Primeira" }])).policy.id, "2");
});

test("a política escolhida é enviada", async () => {
	assert.equal((await enviar([{ id: 1, name: "Primeira" }, DO_PLANO], lista => { lista.value = "1"; })).policy.id, "1");
});
