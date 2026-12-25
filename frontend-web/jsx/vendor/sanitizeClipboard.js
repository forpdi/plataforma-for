/**
 * O Quill 1 põe na página o HTML recebido antes de convertê-lo, e um atributo como onloadstart seria executado
 * (CVE-2021-3163, sem correção). Aqui, o HTML passa antes pelo tratamento de todo conteúdo digitado.
 */
export default function sanitizeClipboard(Quill, sanitize) {
	class SafeClipboard extends Quill.import("modules/clipboard") {
		convert(html) {
			return super.convert(typeof html === "string" ? sanitize(html) : html);
		}
	}
	Quill.register("modules/clipboard", SafeClipboard, true);
}
