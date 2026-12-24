import assert from "node:assert/strict";
import { test } from "node:test";
import tipos from "../../enum/AttributeTypes.json" with { type: "json" };
import { abrir } from "../../../../jsx_forrisco/core/util/tela.mjs";

const texto = (id, name, value) => ({ id, name, type: tipos.TEXT_AREA_FIELD, value });
const tabela = { id: 60, name: "Tabela", type: tipos.TABLE_FIELD, tableFields: { id: 6, attributeId: 60, tableStructures: [], tableInstances: [] } };

async function editar(...documentAttributes) {
	const tela = await abrir("jsx/planning/view/document/DocumentSectionAttributes.jsx", {
		location: { pathname: "/x" }, params: { sectionId: 3, planId: 1 }
	}, ["AttributeForm", "AttributeInput", "Validation"]);
	const documento = tela.store("Document");
	documento.responder("sectionAttributesRetrieved", { id: 3, name: "Seção", leaf: true, documentAttributes });
	tela.instancia.editingAttributes();
	return tela;
}

test("um campo novo é renomeado com o próprio id", async () => {
	const tela = await editar(texto(1, "Missão", "<p>missão</p>"));
	const documento = tela.store("Document");
	tela.store("Structure").responder("attributetypes", []);
	documento.responder("attributecreated", { ...tabela, tableFields: { id: 6 } });
	tela.store("TableFields").responder("tablesavestructures", { id: 6, attributeId: 60, tableStructures: [] });
	documento.responder("attributecreated", texto(2, "Novo"));
	for (const [posicao, id] of [[0, 1], [1, 60], [2, 2]]) {
		tela.instancia.editAttribute("Outro nome", posicao);
		const { attr } = documento.enviados.pop().data;
		assert.equal(attr.id, id);
		assert.equal(attr.name, "Outro nome");
		assert.equal(tela.instancia.state.fields[posicao].label, "Outro nome");
	}
});
