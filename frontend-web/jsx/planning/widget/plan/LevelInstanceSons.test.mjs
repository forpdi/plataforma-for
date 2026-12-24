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
