import assert from "node:assert/strict";
import { test } from "node:test";
import tipos from "../../enum/AttributeTypes.json" with { type: "json" };
import { abrir } from "../../../../jsx_forrisco/core/util/tela.mjs";

const PESSOAS = [{ id: 7, name: "Ana" }, { id: 8, name: "Bia" }];
const ESTRUTURAS = [7, 8].map(id => ({ id, get: () => "Estrutura " + id }));
const LISTAS = {
	"lista de opções": { type: tipos.SELECT_FIELD, optionsField: [{ label: "7" }, { label: "8" }] },
	"responsável": { type: tipos.RESPONSIBLE_FIELD, users: PESSOAS },
	"responsável sem permissão de editar": { type: tipos.RESPONSIBLE_FIELD, users: PESSOAS, disabled: true },
	"plano de metas": { type: tipos.SELECT_PLAN_FIELD, selectPlans: PESSOAS },
	"estrutura": { type: tipos.SELECT_STRUCTURE, options: ESTRUTURAS }
};
const TELAS = {
	"jsx/planning/widget/attributeForm/AttributeInput.jsx": Object.keys(LISTAS),
	"jsx/planning/widget/attributeForm/ListAttributeInput.jsx": Object.keys(LISTAS).slice(0, 4)
};

async function escolhido(arquivo, campo, value) {
	const fieldDef = { name: "campo", label: "Campo", ...campo, value };
	const tela = await abrir(arquivo, { fieldDef: arquivo.includes("ListAttribute") ? Object.assign([fieldDef], fieldDef) : fieldDef });
	return tela.elemento.querySelector("select").value;
}

for (const [arquivo, listas] of Object.entries(TELAS)) {
	for (const lista of listas) {
		test(arquivo + ": " + lista + " mantém o valor que saiu da lista", async () => {
			assert.equal(await escolhido(arquivo, LISTAS[lista], "99"), "99");
			assert.equal(await escolhido(arquivo, LISTAS[lista], "8"), "8");
		});
	}
}

test("sem um plano de metas escolhido, a tela pede para escolher", async () => {
	for (const vazio of [null, undefined]) {
		assert.equal(await escolhido("jsx/planning/widget/attributeForm/AttributeInput.jsx", LISTAS["plano de metas"], vazio), "");
	}
});

test("a tela do responsável mantém quem saiu da instituição, e não escolhe ninguém no lugar", async () => {
	const arquivo = "jsx/planning/view/field/ResponsibleField.jsx";
	for (const valor of ["99", "8", ""]) {
		assert.equal(await escolhido(arquivo, LISTAS["responsável"], valor), valor);
	}
	const vista = await abrir(arquivo, { vizualization: true, fieldDef: { ...LISTAS["responsável"], value: "99" } });
	assert.equal(vista.elemento.textContent, "label.userNotInList");
	const semResponsavel = await abrir(arquivo, { vizualization: true, fieldDef: { ...LISTAS["responsável"], value: null } });
	assert.equal(semResponsavel.elemento.textContent, "");
});
