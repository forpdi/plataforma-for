import assert from "node:assert/strict";
import { test } from "node:test";
import { abrir } from "../../../../../jsx_forrisco/core/util/tela.mjs";

test("o sucesso só aparece depois da resposta, e outra instituição não muda a da página", async () => {
	globalThis.EnvInfo = { company: { id: 1, name: "Minha" } };
	const tela = await abrir("jsx/core/view/system/companies/CompanyEdit.jsx", { params: { modelId: 2 } }, ["Form", "VerticalInput"]);
	const campos = { id: 2, name: "Outra", localization: "Lavras/MG" };
	const modelo = { get: nome => campos[nome], set() {} };
	tela.store("Company").responder("retrieve", modelo);
	tela.instancia.onSubmit({ name: "Outra", localization: "Lavras/MG", logo: "" });
	assert.equal(tela.store("Company").enviados.at(-1).action, "ACTION_UPDATE");
	assert.deepEqual(tela.sucessos, []);
	tela.store("Company").responder("sync", modelo);
	assert.deepEqual(tela.sucessos, ["notification.institution.update"]);
	assert.equal(EnvInfo.company.name, "Minha");
});
