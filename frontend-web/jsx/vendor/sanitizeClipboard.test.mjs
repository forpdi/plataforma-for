import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { createRequire } from "node:module";
import { test } from "node:test";
import { JSDOM } from "jsdom";

const requerer = createRequire(import.meta.url);

test("o editor não executa o HTML que recebe e mantém a formatação", async () => {
	const { window } = new JSDOM("<div id='editor'></div>");
	Object.assign(globalThis, { window, document: window.document, MutationObserver: window.MutationObserver, Node: window.Node, Text: window.Text, HTMLElement: window.HTMLElement });
	window.document.execCommand = () => {};
	const { default: sanitizeClipboard } = await import("./sanitizeClipboard.js");
	const { sanitizeHtml } = await import("../core/util/Html.js");
	const Quill = requerer("quill");
	sanitizeClipboard(Quill, sanitizeHtml);
	const editor = new Quill(window.document.getElementById("editor"));
	const naPagina = [];
	const { set, get } = Object.getOwnPropertyDescriptor(window.Element.prototype, "innerHTML");
	Object.defineProperty(editor.clipboard.container, "innerHTML", { get, set(html) { naPagina.push(html); set.call(this, html); } });
	editor.clipboard.dangerouslyPasteHTML(0, "<p><strong>Meta</strong> <em>ação</em><img src=\"x\" onloadstart=\"alert(1)\" onerror=\"alert(1)\"></p>");
	assert.ok(naPagina.some(html => html.includes("<strong>Meta</strong>")));
	assert.doesNotMatch(naPagina.join(), /onloadstart|onerror/);
	assert.match(editor.root.innerHTML, /<strong>Meta<\/strong> <em>ação<\/em>/);
});

// O Safari deixa a seleção no texto colado, que já saiu da página, e o React 15 falha ao lê-la: a tela perdia o que foi colado.
test("depois de colar, a seleção não aponta para o texto que o editor retirou da página", async () => {
	const { window } = new JSDOM("<p id='fora'>texto</p><div id='editor'></div>");
	Object.assign(globalThis, { window, document: window.document, MutationObserver: window.MutationObserver, Node: window.Node, Text: window.Text, HTMLElement: window.HTMLElement });
	const { default: sanitizeClipboard } = await import("./sanitizeClipboard.js");
	let recebido;
	class Clipboard { convert(html) { recebido = html; return "delta"; } }
	let Safe;
	sanitizeClipboard({ import: () => Clipboard, register: (nome, classe) => { Safe = classe; } }, html => html);
	const area = new Safe();
	area.container = window.document.getElementById("editor");
	area.container.tabIndex = 0;
	const selecao = window.getSelection();

	selecao.selectAllChildren(window.document.getElementById("fora"));
	assert.equal(area.convert("<p>a</p>"), "delta");
	assert.equal(selecao.rangeCount, 1, "Abrir um texto no editor não mexe na seleção da pessoa");

	area.container.focus();
	assert.equal(area.convert(), "delta");
	assert.equal(recebido, undefined);
	assert.equal(selecao.rangeCount, 0);
});

test("o editor das telas usa a proteção", () => {
	assert.match(readFileSync("jsx/vendor/FPDIRichText.jsx", "utf8"), /^sanitizeClipboard\(Quill, sanitizeHtml\);$/m);
});
