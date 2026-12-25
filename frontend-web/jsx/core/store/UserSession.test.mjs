import assert from "node:assert/strict";
import { createRequire } from "node:module";
import { test } from "node:test";
import { abrir } from "../../../jsx_forrisco/core/util/tela.mjs";

const jQuery = createRequire(import.meta.url)("jquery");
Object.assign(globalThis, { $: jQuery, EnvInfo: { baseUrl: "http://localhost/plataforma-for/", company: { id: 1 } }, location: window.location,
	localStorage: { getItem: () => null, setItem() {}, removeItem() {} } });

/** Troca o servidor: cada pedido fica guardado, para o teste responder. */
function servidor() {
	const pedidos = [];
	jQuery.ajax = pedido => pedidos.push(pedido);
	return pedidos;
}

test("a senha padrão das versões anteriores leva à tela de criar outra", async () => {
	const pedidos = servidor();
	const tela = await abrir("jsx/core/view/user/Login.jsx", {}, ["UserSession", "Fluxbone", "Form"]);
	const { default: sessao } = tela.modulo("jsx/core/store/UserSession.jsx");
	let entrou = false;
	sessao.on("login", () => { entrou = true; });
	sessao.login({ email: "admin@forpdi.org", password: "12345" });
	pedidos.at(-1).success({ success: true, data: { passwordToken: "abc" } });
	assert.equal(window.location.hash, "#/reset-password/abc");
	assert.equal(entrou, false);
});

test("a tela do cadastro diz por que um convite não vale", async () => {
	const pedidos = servidor();
	const tela = await abrir("jsx/core/view/user/Register.jsx", { params: { token: "abc" } }, ["UserSession", "Fluxbone"]);
	pedidos.at(-1).error({ status: 400, responseJSON: { message: "Enviamos um novo link para o seu e-mail." } });
	assert.match(tela.elemento.textContent, /Enviamos um novo link para o seu e-mail/);
});

test("as stores de cronogramas e tabelas repassam o nível ao servidor", async () => {
	const pedidos = servidor();
	const tela = await abrir("jsx/planning/view/plan/LevelAttributeInstance.jsx", { location: { pathname: "/x" }, params: { id: 1, levelInstanceId: 5 } },
		["Schedule", "TableFields", "Fluxbone"]);
	tela.modulo("jsx/planning/store/Schedule.jsx").default.customSave({ scheduleInstance: {}, scheduleId: 8, levelInstanceId: 5 });
	tela.modulo("jsx/planning/store/TableFields.jsx").default.customSave({ tableInstance: {}, tableFieldsId: 9, levelInstanceId: 5 });
	assert.deepEqual(pedidos.slice(-2).map(pedido => JSON.parse(pedido.data).levelInstanceId), [5, 5]);
});
