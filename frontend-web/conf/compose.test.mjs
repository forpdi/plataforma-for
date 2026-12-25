import assert from "node:assert/strict";
import { existsSync, readFileSync } from "node:fs";
import { test } from "node:test";

// A construção da imagem só tem a pasta frontend-web. O comando do CLAUDE.md traz também estes arquivos.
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
	assert.match(backend, /^      start_period: 60m$/m, "mover muitos anexos demora, e o Apache não sobe se o prazo acabar");
	assert.match(servico("forpdi-frontend"), /^    depends_on:\n      forpdi-backend:\n        condition: service_healthy$/m);
});

test("o banco não tem porta publicada, e o WildFly só atende a própria máquina", { skip }, () => {
	assert.doesNotMatch(servico("forpdi-database"), /^    (ports|network_mode):/m);
	const portas = [...servico("forpdi-backend").matchAll(/^      - "([\d.:]+)"$/gm)].map(([, porta]) => porta);
	assert.deepEqual(portas, ["127.0.0.1:8009:8009", "127.0.0.1:8080:8080"]);
});

/** O ConfiguracaoDoWildflyTest confere o uso dela no servidor. */
test("a senha do AJP chega ao WildFly e é opcional", { skip }, () => {
	assert.match(servico("forpdi-backend"), /^      AJP_SECRET: \$\{AJP_SECRET:-\}$/m);
});

/** Quem atualiza só troca o código: nada pode depender de um .env, e os volumes antigos não podem ser encobertos. */
test("o sistema sobe sem configuração, com os volumes e a porta das versões anteriores", { skip }, () => {
	const compose = readFileSync(COMPOSE, "utf8");
	assert.doesNotMatch(compose, /env_file|\$\{\w+:?\?/, "Nenhuma variável é obrigatória");
	assert.match(servico("forpdi-frontend"), /^      - "\$\{HTTP_BIND:-80\}:80"$/m);
	for (const pasta of ["/var/lib/mysql", "/var/forpdi"]) {
		assert.ok(!compose.includes(":" + pasta + "\n"), pasta + " tem os dados antigos");
	}
});

test("o README manda procurar a linha que o sistema escreve no log", { skip }, () => {
	const codigo = readFileSync("../backend-java/src/main/java/org/forpdi/system/factory/LegacyUploads.java", "utf8");
	const [, linha] = /LOG\.info\("(Nenhum [^"]+)\."\)/.exec(codigo);
	assert.equal(readFileSync("../README.md", "utf8").split('"' + linha + '"').length - 1, 2, "Com e sem Docker");
});

test("o endereço sugerido para quem usa um proxy não é de uma porta que o sistema já usa", { skip: skip || !existsSync("../.env.exemplo") && "sem o .env.exemplo" }, () => {
	const usadas = [...servico("forpdi-backend").matchAll(/^      - "([\d.]+:\d+):\d+"$/gm)].map(([, porta]) => porta);
	for (const arquivo of ["../README.md", "../.env.exemplo"]) {
		const [, sugerido] = /HTTP_BIND=([\d.:]+)/.exec(readFileSync(arquivo, "utf8"));
		assert.ok(!usadas.includes(sugerido), arquivo + ": " + sugerido);
	}
});
