import assert from "node:assert/strict";
import { before, test } from "node:test";
import { JSDOM } from "jsdom";

let sanitizeHtml;
let markdownToHtml;
let safeUrl;
let htmlToText;

before(async () => {
	// O DOMPurify usa o navegador; aqui, o jsdom faz esse papel.
	const { window } = new JSDOM("");
	globalThis.window = window;
	globalThis.document = window.document;
	({ sanitizeHtml, markdownToHtml, safeUrl, htmlToText } = await import("./Html.js"));
});

/** Carrega o HTML em um documento e lista tudo o que poderia executar código. */
function executaveis(html) {
	const { document } = new JSDOM("<body>" + html).window;
	const achados = [];
	for (const elemento of document.body.querySelectorAll("*")) {
		if (/^(script|iframe|object|embed|form|input|button|style|base|link|meta|svg|math)$/i.test(elemento.tagName)) {
			achados.push(elemento.tagName);
		}
		for (const { name, value } of elemento.attributes) {
			if (/^on/i.test(name) || /^\s*(javascript|vbscript|data:text)/i.test(value)) {
				achados.push(name + "=" + value);
			}
		}
	}
	return achados;
}

test("remove conteúdo executável do HTML e do Markdown", () => {
	const entradas = [
		"<script>x()</script>",
		"<img src=x onerror=x()>",
		"<svg onload=x()></svg>",
		"<a href=\"javascript:x()\">link</a>",
		"<a href=\"java\nscript:x()\">link</a>",
		"<iframe src=\"https://outro.br\"></iframe>",
		"<form action=\"https://outro.br\"><input name=senha><button>Entrar</button></form>",
		"<style>body{display:none}</style>",
		"<math><mtext></p><style><img src=x onerror=x()></style></mtext></math>",
		"[link](javascript:x())",
		"![imagem](x\" onerror=\"x())",
	];
	for (const entrada of entradas) {
		assert.deepEqual(executaveis(sanitizeHtml(entrada)), [], entrada);
		assert.deepEqual(executaveis(markdownToHtml(entrada)), [], entrada);
	}
});

test("mantém a formatação do editor de texto", () => {
	const texto = "<p class=\"ql-align-center\">um <strong>dois</strong> <span style=\"color: red;\">três</span></p>"
		+ "<ul><li>item</li></ul><img src=\"data:image/png;base64,AAAA\">";
	assert.equal(sanitizeHtml(texto), texto);
	assert.equal(markdownToHtml("**um** e *dois*").trim(), "<p><strong>um</strong> e <em>dois</em></p>");
	assert.equal(sanitizeHtml(null), "");
	assert.equal(markdownToHtml(undefined), "");
});

test("não aciona componentes do Bootstrap", () => {
	assert.equal(sanitizeHtml("<a data-toggle=\"tooltip\" data-html=\"true\" title=\"a\">b</a>"), "<a title=\"a\">b</a>");
});

test("não posiciona conteúdo sobre a tela nem usa as classes do sistema", () => {
	assert.equal(sanitizeHtml("<div class=\"modal fade in ql-indent-1\" style=\"position: fixed; inset: 0; z-index: 9999; color: red\">a</div>"),
		"<div class=\"ql-indent-1\" style=\"color: red;\">a</div>");
	for (const estilo of ["position:fixed", "margin: -900px", "transform: scale(90)", "background-color: url(https://a.br/x)",
		"background: red", "color: var(--x)", "width: 100vw", "POSITION : fixed", "color: red: fixed", "/**/position:fixed"]) {
		assert.equal(sanitizeHtml("<p style=\"" + estilo + "\">a</p>"), "<p>a</p>", estilo);
	}
	const cores = "<span style=\"color: rgb(230, 0, 0); background-color: #ffff00;\">a</span>";
	assert.equal(sanitizeHtml(cores), cores);
});

test("links em nova aba não expõem a janela de origem", () => {
	assert.match(sanitizeHtml("<a href=\"https://a.br\" target=\"_blank\">a</a>"), /rel="noopener noreferrer"/);
});

test("ids não podem substituir elementos da página", () => {
	assert.equal(sanitizeHtml("<p id=\"main-body\" name=\"x\">a</p>"), "<p>a</p>");
});

test("o texto do HTML sai sem as marcas e sem montar nada na página", () => {
	for (const metodo of ["createElement", "createRange", "createDocumentFragment"]) {
		document[metodo] = () => assert.fail("O HTML não pode ser montado no documento da tela");
	}
	try {
		assert.equal(htmlToText("<p>Meta <b>1</b> &amp; 2<img src=x onerror=x()></p>"), "Meta 1 & 2");
	} finally {
		["createElement", "createRange", "createDocumentFragment"].forEach(metodo => delete document[metodo]);
	}
	assert.equal(htmlToText("Meta: 100% (até 2027)"), "Meta: 100% (até 2027)");
	assert.equal(htmlToText(null), "");
	assert.equal(htmlToText(undefined), "");
});

test("só aceita endereços relativos, http e https", () => {
	for (const url of ["/upload/a.pdf", "https://a.br/x?y=a:b", "http://a.br", "#/plan/1", "plan/1", ""]) {
		assert.equal(safeUrl(url), url);
	}
	for (const url of ["javascript:x()", " JavaScript:x()", "java\tscript:x()", "\x01javascript:x()", "data:text/html,x",
		"vbscript:x", undefined, null, {}]) {
		assert.equal(safeUrl(url), undefined, String(url));
	}
});
