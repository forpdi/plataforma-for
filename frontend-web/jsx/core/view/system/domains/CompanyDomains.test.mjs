import assert from "node:assert/strict";
import { createRequire } from "node:module";
import { test } from "node:test";
import { abrir } from "../../../../../jsx_forrisco/core/util/tela.mjs";
import { explainErrors } from "../../../util/ajax.js";

const jQuery = createRequire(import.meta.url)("jquery");
Object.assign(globalThis, { $: jQuery, EnvInfo: { company: { id: 1 } }, location: window.location });
explainErrors(jQuery);

/** Troca o servidor: cada pedido fica guardado, para o teste responder. */
function servidor() {
	const pedidos = [];
	jQuery.ajax = pedido => pedidos.push(pedido);
	return pedidos;
}
const queda = () => ({ status: 0, responseText: '{"message":"Sem conexão"}', responseJSON: { message: "Sem conexão" } });

test("uma falha ao listar ou excluir domínios não passa por exclusão", async () => {
	const pedidos = servidor();
	const tela = await abrir("jsx/core/view/system/domains/CompanyDomains.jsx", {}, ["CompanyDomain", "Fluxbone"]);
	pedidos[0].error(queda());
	assert.deepEqual([pedidos.length, tela.sucessos], [1, []], "sem listar de novo, sem parar");
	assert.ok(tela.instancia.state.error);
	assert.ok(tela.elemento.querySelector("[role=alert]").textContent.includes(tela.instancia.state.error), "o motivo aparece");
	assert.equal(tela.instancia.state.loading, false);
	tela.instancia.deleteRecord({ id: 3, host: "a.edu.br" });
	pedidos[1].error(queda());
	assert.deepEqual([pedidos.length, tela.sucessos], [2, []]);
	assert.ok(tela.instancia.state.error);
	tela.instancia.deleteRecord({ id: 3, host: "a.edu.br" });
	pedidos[2].success({ success: true, data: { host: "a.edu.br" } });
	assert.deepEqual(tela.sucessos, ["notification.domain.delete"]);
	pedidos[3].success({ data: [], total: 0 }, "success", {});
	assert.equal(tela.instancia.state.error, null, "o motivo some quando a lista volta");
});

test("criar um domínio volta à lista", async () => {
	const pedidos = servidor();
	const tela = await abrir("jsx/core/view/system/domains/CompanyDomainEdit.jsx", { params: {} }, ["CompanyDomain", "Fluxbone"]);
	const paginas = [];
	tela.instancia.context.router.push = pagina => paginas.push(pagina);
	tela.modulo("jsx/core/store/CompanyDomain.jsx").default.save({ host: "a.edu.br", baseUrl: "https://a.edu.br", company: { id: 1 } });
	pedidos.find(({ method }) => method === "POST").success({ success: true, data: { id: 4 } });
	assert.deepEqual(paginas, ["/system/domains"]);
});

test("excluir uma pessoa da lista mostra só o sucesso", async () => {
	const pedidos = servidor();
	const tela = await abrir("jsx/core/view/user/Users.jsx", { location: { pathname: "/users" }, params: {} }, ["User", "Fluxbone"]);
	const { default: store } = tela.modulo("jsx/core/store/User.jsx");
	store.add({ id: 5, name: "Ana" });
	tela.instancia.refs.pagination = { state: { page: 1, pageSize: 5 } };
	tela.instancia.removeUser(5);
	pedidos.find(({ method }) => method === "DELETE").success({ success: true, data: { id: 5 } });
	assert.deepEqual([tela.sucessos, tela.avisos], [["label.success.removerUser"], []]);
});

test("uma falha ao listar instituições não passa por exclusão", async () => {
	const pedidos = servidor();
	const tela = await abrir("jsx/core/view/system/companies/Companies.jsx", {}, ["Company", "Fluxbone"]);
	const eventos = [];
	tela.modulo("jsx/core/store/Company.jsx").default.on("all", evento => eventos.push(evento));
	pedidos[0].error(queda());
	assert.deepEqual([eventos.includes("remove"), eventos.includes("fail")], [false, true]);
	assert.equal(tela.instancia.state.loading, false);
	tela.modulo("jsx/core/store/Company.jsx").default.trigger("companies-listed", { data: [], total: 0 }, { page: 1 });
	assert.equal(tela.instancia.state.error, null, "o motivo some quando a lista volta");
});
