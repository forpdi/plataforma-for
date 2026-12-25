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

test("do Bootstrap 3, só vão os componentes que as telas usam", () => {
	const app = readFileSync("app.js", "utf8");
	assert.deepEqual([...app.matchAll(/require\("bootstrap([^"]*)"\)/g)].map(([, parte]) => parte), ["/js/transition", "/js/dropdown", "/js/modal"]);
});

test("o editor das telas usa a proteção", () => {
	assert.match(readFileSync("jsx/vendor/FPDIRichText.jsx", "utf8"), /^sanitizeClipboard\(Quill, sanitizeHtml\);$/m);
});
