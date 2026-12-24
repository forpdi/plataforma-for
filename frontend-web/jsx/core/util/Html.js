import DOMPurify from "dompurify";
import { marked } from "marked";

/**
 * Tratamento de conteúdo digitado pelos usuários. Todo HTML que vai para
 * dangerouslySetInnerHTML ou innerHTML passa por aqui. Para texto simples, use os
 * elementos do React ou textContent.
 */

// Formatação produzida pelo editor de texto. Formulários e estilos globais ficam de fora
// porque permitiriam imitar telas do sistema.
const OPTIONS = {
	USE_PROFILES: { html: true },
	FORBID_TAGS: ["style", "form", "input", "button", "textarea", "select", "option", "dialog"],
	FORBID_ATTR: ["id", "name"],
	ADD_ATTR: ["target"],
	// O Bootstrap 3 executa componentes a partir destes atributos (CVE-2024-6485 e CVE-2025-1647).
	ALLOW_DATA_ATTR: false,
};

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
