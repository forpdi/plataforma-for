import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";
import decodeText from "./decodeText.js";

test("um CSV do Excel, em Windows-1252, mantém os acentos", () => {
	for (const codificacao of ["utf8", "latin1"]) {
		assert.equal(decodeText(new Uint8Array(Buffer.from("João;joao@a.edu.br", codificacao))), "João;joao@a.edu.br");
	}
	assert.equal(decodeText(new Uint8Array([0xEF, 0xBB, 0xBF, 0x41])), "A", "sem a marca do início do arquivo");
	assert.match(readFileSync("jsx/core/view/user/Users.jsx", "utf8"), /reader\.readAsArrayBuffer\(file\);[\s\S]{0,120}decodeText\(event\.target\.result\)/);
});
