import assert from "node:assert/strict";
import { test } from "node:test";
import tipos from "../../enum/AttributeTypes.json" with { type: "json" };
import { abrir } from "../../../../jsx_forrisco/core/util/tela.mjs";

/** O que aparece no campo ao editar um valor já gravado. */
async function naEdicao(type, attributeInstance) {
	const tela = await abrir("jsx/planning/view/plan/LevelAttributeInstance.jsx", {
		location: { pathname: "/x" }, route: { path: "x" }, params: { id: 1, planId: 1, levelInstanceId: 5 }
	});
	tela.store("Structure").responder("levelAttributeRetrieved", { data: {
		id: 5, name: "Meta", plan: { id: 1, name: "Plano", begin: "01/01/2026 00:00:00", end: "31/12/2026 00:00:00" }, parents: [], level: { name: "Meta", attributes: [{ id: 1, label: "Valor", type, attributeInstance }] }
	} });
	return tela.instancia.state.fields.find(campo => campo.type === type).editModeValue;
}

test("o número gravado volta igual para a edição, qualquer que seja a tela em que foi digitado", async () => {
	for (const tipo of [tipos.NUMBER_FIELD, tipos.CURRENCY_FIELD, tipos.PERCENTAGE_FIELD]) {
		for (const value of ["1234,56", "1234.56", "R$ 1.234,56"]) {
			assert.equal(await naEdicao(tipo, { value, valueAsNumber: 1234.56 }), "1234,56", tipo + " " + value);
		}
		assert.equal(await naEdicao(tipo, { value: "0", valueAsNumber: 0 }), "0", "Zero não some, ou seria apagado ao salvar");
		assert.ok(!await naEdicao(tipo, undefined), tipo);
	}
});
