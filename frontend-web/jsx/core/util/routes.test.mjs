import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { createRequire } from "node:module";
import { test } from "node:test";
import babel from "@babel/core";
import { JSDOM } from "jsdom";

const { window } = new JSDOM("<div id='tela'></div>", { url: "http://localhost/" });
Object.assign(globalThis, { window, document: window.document });
const requerer = createRequire(import.meta.url);
const React = requerer("react");
const ReactDOM = requerer("react-dom");
const { Router, Route, createMemoryHistory } = requerer("react-router");
const pasta = new URL(".", import.meta.url);
const { code } = babel.transformSync(readFileSync(new URL("routes.js", pasta), "utf8"), { filename: new URL("routes.js", pasta).pathname });
const modulo = { exports: {} };
new Function("require", "module", "exports", code)(requerer, modulo, modulo.exports);
const createElement = modulo.exports.default;

test("cada registro abre uma tela nova, e a que contém as outras continua a mesma", () => {
	let montagens = [];
	const tela = (nome, conteudo) => React.createClass({
		componentDidMount: () => montagens.push(nome),
		render() { return conteudo(this.props); }
	});
	const Lista = tela("lista", ({ children }) => React.createElement("div", null, children));
	const Formulario = tela("formulário", ({ params }) => React.createElement("input", { defaultValue: "registro " + params.id }));
	const historia = createMemoryHistory("/lista/1");
	const elemento = document.getElementById("tela");
	ReactDOM.render(React.createElement(Router, { history: historia, createElement },
		React.createElement(Route, { path: "/lista", component: Lista }, React.createElement(Route, { path: ":id", component: Formulario }))), elemento);
	assert.deepEqual(montagens, ["formulário", "lista"]);
	elemento.querySelector("input").value = "digitado no 1";

	montagens = [];
	historia.push("/lista/1?aba=2");
	assert.equal(elemento.querySelector("input").value, "digitado no 1", "o mesmo registro mantém o que foi digitado");
	historia.push("/lista/2");
	assert.equal(elemento.querySelector("input").value, "registro 2");
	historia.push("/lista");
	historia.push("/lista/2");
	assert.deepEqual(montagens, ["formulário", "formulário"], "a lista não é montada de novo");
});

test("as rotas do sistema usam essa regra", () => {
	assert.match(readFileSync(new URL("../../AppSetup.jsx", pasta), "utf8"), /<Router history=\{hashHistory\} createElement=\{createElement\}>/);
});
