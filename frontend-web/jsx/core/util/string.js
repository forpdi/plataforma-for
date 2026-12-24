/**
 * Texto com os métodos usados nas telas. Substitui o pacote "string", que não é mais
 * mantido e tem expressões regulares lentas (CVE-2017-16116).
 */
class Text {
	constructor(value) {
		this.s = value === null || value === undefined ? value : String(value);
		this.length = this.s === null || this.s === undefined ? -1 : this.s.length;
	}

	isEmpty() {
		return this.s === null || this.s === undefined || this.s.trim() === "";
	}

	trim() {
		return new Text((this.s || "").trim());
	}

	substr(start, length) {
		return new Text((this.s || "").substr(start, length));
	}

	substring(start, end) {
		return new Text((this.s || "").substring(start, end));
	}

	concat(...others) {
		return new Text((this.s || "").concat(...others));
	}

	/** Corta o texto no fim de uma palavra e acrescenta o sufixo. */
	truncate(length, suffix = "...") {
		const text = this.s || "";
		if (text.length <= length) {
			return new Text(text);
		}
		const space = text.lastIndexOf(" ", length);
		return new Text(text.slice(0, space > 0 ? space : length).trimEnd() + suffix);
	}

	toString() {
		return this.s;
	}

	valueOf() {
		return this.s;
	}
}

export default function string(value) {
	return new Text(value);
}

/** Texto digitado em um campo com máscara, sem os sublinhados das posições vazias. */
export const maskedText = mask => mask.getRawValue().replace(/_/g, "").trim();

/** O número sem o símbolo, como em "R$ 1.234,56" ou "5%", para um campo que só aceita dígitos e vírgula. */
export const numberToEdit = text => String(text === null || text === undefined ? "" : text).replace(/[^\d,]/g, "");
