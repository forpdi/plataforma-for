import assert from "node:assert/strict";
import { test } from "node:test";
import { changeDate, discardDates } from "./dateField.js";

test("cancelar a edição volta à data gravada, mesmo depois de duas escolhas", () => {
	const campos = [{ name: "nome", value: "A" }, { name: "inicio", value: "01/02/2026" }];
	for (const vez of [1, 2]) {
		changeDate(campos[1], "05/02/2026");
		changeDate(campos[1], "06/02/2026");
		assert.equal(campos[1].value, "06/02/2026", "vez " + vez);
		discardDates(campos);
		assert.deepEqual(campos, [{ name: "nome", value: "A" }, { name: "inicio", value: "01/02/2026" }]);
	}
});
