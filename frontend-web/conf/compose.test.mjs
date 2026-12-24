import assert from "node:assert/strict";
import { existsSync, readFileSync } from "node:fs";
import { test } from "node:test";

// A construção da imagem só tem a pasta frontend-web. O comando do CLAUDE.md traz também este arquivo.
const COMPOSE = "../docker-compose.yml";
const skip = !existsSync(COMPOSE) && "sem o docker-compose.yml";

/** Trecho de um serviço, sem os comentários. */
function servico(nome) {
	const texto = readFileSync(COMPOSE, "utf8").replace(/^\s*#.*\n/gm, "");
	return new RegExp("^  " + nome + ":\\n((?:    .*\\n)+)", "m").exec(texto)[1];
}

test("o Apache só sobe depois que os anexos antigos saem da pasta pública", { skip }, () => {
	const backend = servico("forpdi-backend");
	assert.match(backend, /^    healthcheck:\n      test: \["CMD", "curl", "-sf", .*\/plataforma-for\/environment"\]$/m);
	assert.match(backend, /^      start_period: 10m$/m);
	assert.match(servico("forpdi-frontend"), /^    depends_on:\n      forpdi-backend:\n        condition: service_healthy$/m);
});

test("o banco e o WildFly não têm portas publicadas", { skip }, () => {
	for (const nome of ["forpdi-database", "forpdi-backend"]) {
		assert.doesNotMatch(servico(nome), /^    (ports|network_mode):/m, nome);
	}
});
