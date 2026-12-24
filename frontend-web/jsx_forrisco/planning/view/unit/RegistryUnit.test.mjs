import assert from "node:assert/strict";
import { test } from "node:test";
import { abrir } from "../../../core/util/tela.mjs";

const RECUSA = { msg: "Já existe uma unidade com este nome.", data: { id: null } };

test("a recusa de uma unidade ou subunidade mostra o motivo e mantém o formulário", async () => {
	for (const [arquivo, evento] of [["RegistryUnit", "unitcreated"], ["RegistrySubunit", "subunitCreated"]]) {
		const tela = await abrir("jsx_forrisco/planning/view/unit/" + arquivo + ".jsx", { params: { planRiskId: 1, unitId: 2 }, location: { pathname: "/x" } });
		const paginas = [];
		Object.assign(tela.instancia.context.router, { push: pagina => paginas.push(pagina) });
		tela.store("Unit").responder(evento, RECUSA);
		assert.deepEqual([tela.avisos, tela.sucessos, paginas], [[RECUSA.msg], [], []], arquivo);
		tela.store("Unit").responder(evento, { data: { id: 9 } });
		assert.deepEqual([tela.avisos.length, tela.sucessos.length, paginas.length], [1, 1, 1], arquivo);
	}
});

test("a árvore não recebe uma unidade recusada", async () => {
	const tela = await abrir("jsx_forrisco/planning/widget/unit/UnitTree.jsx", { planRisk: { id: 1 }, params: {}, location: { pathname: "/x" } });
	const nos = [{ id: 1, children: [{}, {}, {}] }, {}];
	tela.instancia.setState({ treeItensUnit: nos });
	tela.store("Unit").responder("unitcreated", RECUSA);
	tela.store("Unit").responder("subunitCreated", RECUSA);
	assert.equal(tela.instancia.state.treeItensUnit.length, 2);
});
