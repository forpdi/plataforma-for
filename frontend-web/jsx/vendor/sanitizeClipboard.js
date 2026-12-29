/**
 * O Quill 1 põe na página o HTML recebido antes de convertê-lo, e um atributo como onloadstart seria executado
 * (CVE-2021-3163, sem correção). Aqui, o HTML passa antes pelo tratamento de todo conteúdo digitado.
 */
export default function sanitizeClipboard(Quill, sanitize) {
	class SafeClipboard extends Quill.import("modules/clipboard") {
		convert(html) {
			const delta = super.convert(typeof html === "string" ? sanitize(html) : html);
			// Ao colar, o foco está na área de transferência do Quill, que ele acabou de esvaziar. O Safari mantém a seleção no texto
			// que saiu, o React 15 falha ao lê-la e a tela não guarda o que foi colado. O Quill refaz a seleção em seguida.
			if (document.activeElement === this.container) {
				window.getSelection().removeAllRanges();
			}
			return delta;
		}
	}
	Quill.register("modules/clipboard", SafeClipboard, true);
}
