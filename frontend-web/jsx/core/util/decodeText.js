/** O texto de um arquivo em UTF-8 ou, se não for, em Windows-1252, que é como o Excel salva CSV no Brasil. */
export default function decodeText(buffer) {
	try {
		return new TextDecoder("utf-8", { fatal: true }).decode(buffer);
	} catch {
		return new TextDecoder("windows-1252").decode(buffer);
	}
}
