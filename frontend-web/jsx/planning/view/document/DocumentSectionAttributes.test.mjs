import assert from "node:assert/strict";
import { test } from "node:test";
import tipos from "../../enum/AttributeTypes.json" with { type: "json" };
import { abrir } from "../../../../jsx_forrisco/core/util/tela.mjs";

const texto = (id, name, value) => ({ id, name, type: tipos.TEXT_AREA_FIELD, value });
const plano = (value, ...ids) => ({ id: 50, name: "Plano de metas", type: tipos.SELECT_PLAN_FIELD, value,
	selectPlans: ids.map(id => ({ id, name: "Plano " + id })) });
const tabela = { id: 60, name: "Tabela", type: tipos.TABLE_FIELD, tableFields: { id: 6, attributeId: 60, tableStructures: [], tableInstances: [] } };
const objetivos = { id: 70, name: "Objetivos", type: tipos.STRATEGIC_OBJECTIVE_FIELD, strategicObjectives: [], selectPlans: [] };

async function editar(...documentAttributes) {
	const tela = await abrir("jsx/planning/view/document/DocumentSectionAttributes.jsx", {
		location: { pathname: "/x" }, params: { sectionId: 3, planId: 1 }
	}, ["AttributeForm", "AttributeInput", "Validation"]);
	const documento = tela.store("Document");
	documento.responder("sectionAttributesRetrieved", { id: 3, name: "Seção", leaf: true, documentAttributes });
	tela.instancia.editingAttributes();
	tela.salvos = () => {
		tela.enviar();
		return documento.enviados.filter(({ action }) => action === "ACTION_SAVE_SECTIONATTRIBUTES").pop().data.documentSection.documentAttributes;
	};
	return tela;
}

test("cada texto é gravado no próprio campo, mesmo depois de um campo vazio", async () => {
	const tela = await editar(texto(1, "Missão"), texto(2, "Visão", "<p>visão</p>"), texto(3, "Valores", "<p>valores</p>"));
	assert.deepEqual(tela.salvos(), [{ id: 2, value: "<p>visão</p>" }, { id: 3, value: "<p>valores</p>" }]);
});

test("campos sem valor próprio não deslocam os seguintes", async () => {
	const tela = await editar(texto(1, "Antes", "<p>antes</p>"), tabela, objetivos, plano(undefined), texto(2, "Depois", "<p>depois</p>"));
	assert.deepEqual(tela.salvos(), [{ id: 1, value: "<p>antes</p>" }, { id: 2, value: "<p>depois</p>" }]);
});

test("um texto apagado é gravado em branco", async () => {
	const tela = await editar(texto(1, "Missão", "<p>missão</p>"), texto(2, "Visão", "<p>visão</p>"));
	tela.digitar(tela.elemento.querySelector("textarea"), "<p><br></p>");
	assert.deepEqual(tela.salvos(), [{ id: 1, value: null }, { id: 2, value: "<p>visão</p>" }]);
});

test("um plano de metas nunca escolhido não é gravado, e o escolhido é", async () => {
	const tela = await editar(plano(undefined, 8, 9), texto(2, "Comentário", "<p>x</p>"));
	const lista = tela.elemento.querySelector("select");
	assert.equal(lista.value, "");
	assert.deepEqual(tela.salvos(), [{ id: 2, value: "<p>x</p>" }]);
	lista.value = "9";
	assert.deepEqual(tela.salvos()[0], { id: 50, value: "9" });
	assert.deepEqual((await editar(plano("7", 8, 9))).salvos(), [{ id: 50, value: "7" }], "um plano que saiu da lista continua");
});

test("um campo novo é gravado e renomeado com o próprio id", async () => {
	const tela = await editar(texto(1, "Missão", "<p>missão</p>"));
	const documento = tela.store("Document");
	tela.store("Structure").responder("attributetypes", []);
	documento.responder("attributecreated", { ...tabela, tableFields: { id: 6 } });
	tela.store("TableFields").responder("tablesavestructures", { id: 6, attributeId: 60, tableStructures: [] });
	documento.responder("attributecreated", texto(2, "Novo"));
	tela.instancia.forceUpdate();
	tela.digitar([...tela.elemento.querySelectorAll("textarea")].pop(), "<p>novo</p>");
	assert.deepEqual(tela.salvos(), [{ id: 1, value: "<p>missão</p>" }, { id: 2, value: "<p>novo</p>" }]);
	for (const [posicao, id] of [[0, 1], [1, 60], [2, 2]]) {
		tela.instancia.editAttribute("Outro nome", posicao);
		const { attr } = documento.enviados.pop().data;
		assert.equal(attr.id, id);
		assert.equal(attr.name, "Outro nome");
		assert.equal(tela.instancia.state.fields[posicao].label, "Outro nome");
	}
});
