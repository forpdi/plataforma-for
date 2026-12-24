import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { createRequire } from "node:module";
import { test } from "node:test";
import babel from "@babel/core";
import { JSDOM } from "jsdom";

const { window } = new JSDOM("<body><div id='tela'></div></body>", { url: "http://localhost/" });
Object.assign(globalThis, { window, document: window.document, BACKEND_URL: "/api/", EnvInfo: { messages: { um: "Meta", dois: "Indicador" } } });
const requerer = createRequire(import.meta.url);
const React = requerer("react");
const ReactDOM = requerer("react-dom");
const { Simulate } = requerer("react-dom/test-utils");
const jQuery = requerer("jquery");

const arquivo = new URL("Messages.jsx", import.meta.url);
const { code } = babel.transformSync(readFileSync(arquivo, "utf8"), { filename: arquivo.pathname });
const modulo = { exports: {} };
const doProjeto = { "forpdi/jsx/core/util/string.js": { __esModule: true, ...await import("./string.js") }, "forpdi/jsx/core/store/UserSession.jsx": {},
	"forpdi/jsx/planning/enum/PermissionsTypes.json": {} };
new Function("require", "module", "exports", code)(nome => doProjeto[nome] || requerer(nome), modulo, modulo.exports);
const Messages = modulo.exports.default;

const avisos = [];
const Contexto = React.createClass({
	childContextTypes: { roles: React.PropTypes.any, permissions: React.PropTypes.any, toastr: React.PropTypes.any },
	getChildContext: () => ({ roles: { ADMIN: true }, permissions: [], toastr: { addAlertError: texto => avisos.push(texto) } }),
	render: () => React.createElement("div", null, Messages.getEditable("um", "um"), Messages.getEditable("dois", "dois"))
});
const abrir = nome => Simulate.contextMenu(document.querySelector("." + nome));
const campo = () => document.querySelector("#message-edit-container input");
const confirmar = texto => {
	campo().value = texto;
	Simulate.submit(document.querySelector("#message-edit-container form"));
};
const textos = () => ["um", "dois"].map(nome => document.querySelector("." + nome).textContent);

test("cada texto é editado a partir do valor atual dele", () => {
	const pedidos = [];
	jQuery.ajax = pedido => pedidos.push(pedido);
	ReactDOM.render(React.createElement(Contexto), document.getElementById("tela"));
	abrir("um");
	abrir("dois");
	assert.equal(campo().value, "Indicador", "sem o do texto aberto antes");
	confirmar("KPI");
	assert.deepEqual(JSON.parse(pedidos[0].data), { key: "dois", value: "KPI" });
	pedidos[0].success();
	assert.deepEqual(textos(), ["Meta", "KPI"]);
	assert.equal(Messages.get("dois"), "KPI", "as próximas telas mostram o texto novo");
	abrir("dois");
	assert.equal(campo().value, "KPI");

	confirmar("Outro");
	pedidos[1].error();
	assert.deepEqual([textos(), avisos], [["Meta", "KPI"], ["Não foi possível alterar o texto."]]);
});
