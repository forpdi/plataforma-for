import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { createRequire } from "node:module";
import { test } from "node:test";
import { JSDOM } from "jsdom";
import { ERRO_SEM_MENSAGEM, explainErrors } from "./ajax.js";

const jQuery = createRequire(import.meta.url)("jquery")(new JSDOM("", { url: "http://localhost/" }).window);
explainErrors(jQuery);

/** Faz uma requisição que recebe esta resposta e devolve a mensagem que a tela lê. */
function mensagem(status, texto) {
	jQuery.ajaxTransport("+*", () => ({ send: (cabecalhos, concluir) => concluir(status, "erro", { text: texto }), abort() {} }));
	return new Promise((resolver, rejeitar) => jQuery.ajax({
		url: "/", dataType: "json", success: rejeitar, error: xhr => {
			assert.deepEqual(JSON.parse(xhr.responseText), xhr.responseJSON);
			resolver(xhr.responseJSON.message);
		}
	}));
}

test("toda falha tem uma mensagem, mesmo sem resposta do sistema", async () => {
	assert.equal(await mensagem(400, '{"message":"Nome inválido"}'), "Nome inválido");
	assert.equal(await mensagem(503, "<html>Em atualização</html>"), ERRO_SEM_MENSAGEM);
	assert.equal(await mensagem(0, ""), ERRO_SEM_MENSAGEM);
});

test("as telas usam essa regra", () => {
	assert.match(readFileSync("jsx/AppSetup.jsx", "utf8"), /^explainErrors\(jQuery\);$/m);
});
