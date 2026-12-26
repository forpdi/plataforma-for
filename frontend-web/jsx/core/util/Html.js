import DOMPurify from "dompurify";
import { marked } from "marked";

/**
 * Tratamento de conteúdo digitado pelos usuários. Todo HTML que vai para
 * dangerouslySetInnerHTML ou innerHTML passa por aqui. Para texto simples, use os
 * elementos do React ou textContent.
 */

// Só passa a formatação produzida pelo editor de texto. Formulários, posicionamento e as
// classes do sistema ficam de fora porque permitiriam imitar as telas ou cobri-las.
const STYLES = ["color", "background-color", "text-align", "text-decoration", "font-weight", "font-style"];
const EDITOR_CLASS = /^ql-[\w-]+$/;

const OPTIONS = {
	USE_PROFILES: { html: true },
	FORBID_TAGS: ["style", "form", "input", "button", "textarea", "select", "option", "dialog"],
	FORBID_ATTR: ["id", "name"],
	ADD_ATTR: ["target"],
	// O Bootstrap 3 executa componentes a partir destes atributos (CVE-2024-6485 e CVE-2025-1647).
	ALLOW_DATA_ATTR: false,
};

/** Mantém só as propriedades de texto. O valor não pode ter url() nem outra função que carregue conteúdo. */
function safeStyle(style) {
	return style.split(";").map((declaration) => declaration.split(":").map((part) => part.trim()))
		.filter(([name, value, ...rest]) => STYLES.includes(name.toLowerCase()) && value && rest.length === 0
			&& /^(#[\da-f]{3,8}|[a-z-]+|\d{3}|rgba?\([\d\s.,%]+\))$/i.test(value))
		.map(([name, value]) => name + ": " + value + ";").join(" ");
}

DOMPurify.addHook("uponSanitizeAttribute", (node, attribute) => {
	if (attribute.attrName === "style") {
		attribute.attrValue = safeStyle(attribute.attrValue);
	} else if (attribute.attrName === "class") {
		attribute.attrValue = attribute.attrValue.split(/\s+/).filter((name) => EDITOR_CLASS.test(name)).join(" ");
	} else {
		return;
	}
	attribute.keepAttr = attribute.attrValue !== "";
});

DOMPurify.addHook("afterSanitizeAttributes", (node) => {
	if (node.tagName === "A" && node.getAttribute("target")) {
		node.setAttribute("rel", "noopener noreferrer");
	}
});

/** Remove do HTML tudo o que não seja formatação. */
export function sanitizeHtml(html) {
	return DOMPurify.sanitize(html === null || html === undefined ? "" : String(html), OPTIONS);
}

/** Converte Markdown em HTML já tratado. */
export function markdownToHtml(text) {
	return sanitizeHtml(marked.parse(text || ""));
}

/** Devolve só o texto do HTML. O documento criado aqui não executa nem carrega nada, ao contrário do que o jQuery monta. */
export function htmlToText(html) {
	return new window.DOMParser().parseFromString(html === null || html === undefined ? "" : String(html), "text/html").body.textContent;
}

/** Devolve o endereço se ele for relativo, http ou https. Caso contrário, undefined. */
export function safeUrl(url) {
	if (typeof url !== "string") {
		return undefined;
	}
	// Os navegadores ignoram espaços e caracteres de controle no esquema.
	const normalized = url.replace(/[\x00-\x20\x7f-\x9f]/g, "");
	const scheme = /^([^/?#:]*):/.exec(normalized);
	return !scheme || /^https?$/i.test(scheme[1]) ? url : undefined;
}
