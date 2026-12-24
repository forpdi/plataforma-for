import assert from "node:assert/strict";
import { test } from "node:test";
import { abrir } from "../../../../jsx_forrisco/core/util/tela.mjs";

globalThis.EnvInfo = { company: { id: 1 } };

test("a recusa de um convite mostra o motivo e libera o formulário", async () => {
	const tela = await abrir("jsx/core/view/user/Users.jsx", { location: { pathname: "/users" }, params: {} });
	const store = tela.store("User");
	store.responder("retrieve-user", { data: [], total: 0 });
	tela.instancia.setState({ loadingSend: true, loadingCreate: true });
	const pedidos = store.enviados.length;
	store.responder("fail", "Já existe uma pessoa com este e-mail.");
	assert.deepEqual(tela.avisos, ["Já existe uma pessoa com este e-mail."]);
	assert.deepEqual([tela.instancia.state.loadingSend, tela.instancia.state.loadingCreate], [false, false]);
	assert.equal(store.enviados.length, pedidos, "pedir de novo repetiria a recusa sem parar");
});
