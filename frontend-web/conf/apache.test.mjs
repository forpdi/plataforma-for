import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";

const semComentarios = (arquivo) => readFileSync("conf/" + arquivo, "utf8").replace(/^\s*#.*$/gm, "");
const servidor = semComentarios("httpd.conf");
const regras = semComentarios("plataforma-for.conf");

test("só o proxy configurado informa o IP de quem acessa", () => {
	assert.match(servidor, /^RemoteIPHeader X-Forwarded-For$/m);
	assert.match(servidor, /^RemoteIPInternalProxy \$\{TRUSTED_PROXY\}$/m);
	// Com "early", o cabeçalho sumiria antes de ser lido, e todos teriam o IP do proxy.
	assert.match(servidor, /^RequestHeader unset X-Forwarded-For$/m);
	for (const nome of ["X-Forwarded-Host", "X-Forwarded-Proto", "X-Forwarded-Port", "Forwarded"]) {
		assert.match(servidor, new RegExp("^RequestHeader unset " + nome + " early$", "m"));
	}
});

test("a política de conteúdo não permite scripts embutidos nem de outros sites", () => {
	const scripts = /script-src ([^;]+);/.exec(regras)[1].split(" ");
	assert.deepEqual(scripts, ["'self'", "https://www.gstatic.com"]);
	assert.match(regras, /object-src 'none'/);
	assert.match(regras, /frame-ancestors 'none'/);
});
