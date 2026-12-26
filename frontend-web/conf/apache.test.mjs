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
	for (const nome of ["X-Forwarded-Host", "X-Forwarded-Port", "Forwarded"]) {
		assert.match(servidor, new RegExp("^RequestHeader unset " + nome + " early$", "m"));
	}
});

test("a política de conteúdo não permite scripts embutidos nem de outros sites", () => {
	const scripts = /script-src ([^;]+);/.exec(regras)[1].split(" ");
	assert.deepEqual(scripts, ["'self'", "https://www.gstatic.com/charts/"], "Do Google, só os gráficos: o endereço também publica outras bibliotecas");
	assert.doesNotMatch(regras, /gstatic\.com(?!\/charts\/)/);
	assert.match(regras, /object-src 'none'/);
	assert.match(regras, /frame-ancestors 'none'/);
});

test("arquivos enviados não executam código nem abrem no domínio do sistema", () => {
	assert.match(regras, /<Location "\/upload\/">\s*Header always set Content-Security-Policy "default-src 'none'; sandbox"/);
	const baixados = new RegExp(/<LocationMatch "([^"]+)">\s*Header always set Content-Disposition "attachment"/.exec(regras)[1]
		.replace("(?i:", "(?:"));
	for (const nome of ["a.pdf", "a.svg", "a.html", "a.png.html", "semextensao"]) {
		assert.ok(baixados.test("/upload/" + nome), nome);
	}
	for (const nome of ["a.png", "a.jpg", "a.jpeg", "a.gif", "a.bmp"]) {
		assert.ok(!baixados.test("/upload/" + nome), nome);
	}
});

test("o Apache só carrega o necessário e envia os cabeçalhos de segurança", () => {
	assert.doesNotMatch(servidor, /mod_(status|info|cgid?|autoindex|userdir|dav|proxy_ajp|php)/);
	assert.match(servidor, /^TraceEnable Off$/m);
	assert.match(servidor, /^ServerTokens Prod$/m);
	assert.match(servidor, /<Directory \/>[^<]*Require all denied/);
	assert.match(regras, /X-Content-Type-Options "nosniff"/);
	// Valeria para todas as portas do endereço, inclusive para outros sistemas sem HTTPS: cabe ao proxy decidir.
	assert.doesNotMatch(servidor + regras, /Strict-Transport-Security/);
});

test("só o caminho da aplicação chega ao backend, por HTTP", () => {
	assert.match(servidor, /<Location "\/plataforma-for\/">\s*ProxyPreserveHost On\s*ProxyPass "http:\/\/forpdi-backend:8080\/plataforma-for\/" timeout=900\s*<\/Location>/);
	assert.equal(servidor.match(/ProxyPass/g).length, 1);
	assert.doesNotMatch(servidor, /ajp:/);
	// O mesmo limite está em BackupAndRestoreController.fbkupload. O LimitRequestBody não vale para o que passa pelo proxy.
	assert.match(regras, /<Location "\/plataforma-for\/">[^<]*<RequireAll>\s*Require expr "-z %\{HTTP:Transfer-Encoding\}"\s*Require expr "%\{HTTP:Content-Length\} -le 10485760"/);
	// Os pedidos sem efeito não podem trazer um corpo, que o WildFly gravaria em disco.
	assert.match(regras, /Require expr "-z %\{HTTP:Content-Length\} \|\| %\{HTTP:Content-Length\} -eq 0 \|\| %\{REQUEST_METHOD\} !~ \/\^\(GET\|HEAD\)\$\/"\s*<\/RequireAll>/);
	// Com isto, o Apache guardaria o corpo inteiro antes de repassar.
	assert.doesNotMatch(servidor + regras, /proxy-sendcl/);
});

test("o código dos links pessoais não vai para o log de acesso", () => {
	const formatos = Object.fromEntries([...servidor.matchAll(/^LogFormat "(.*)" (\w+)$/gm)].map(([, texto, nome]) => [nome, texto]));
	const registros = [...servidor.matchAll(/^CustomLog \S+ (\w+) "expr=(!?)\(?%\{REQUEST_URI\} =~ m#(.*?)#\)?"$/gm)];
	assert.equal(registros.length, servidor.match(/^\s*CustomLog/gm).length, "Todo log tem uma condição");
	for (const caminho of ["/plataforma-for/api/user/register/codigo", "/plataforma-for/api/user/reset/codigo", "/plataforma-for/api/user"]) {
		const usados = registros.filter(([, , negada, padrao]) => new RegExp(padrao).test(caminho) !== Boolean(negada));
		assert.equal(usados.length, 1, caminho);
		assert.equal(/%U|%r|%f|%q/.test(formatos[usados[0][1]]), !caminho.endsWith("codigo"), caminho);
	}
});

test("a pasta de uploads só publica imagens", () => {
	const negados = new RegExp(/<LocationMatch "([^"]+)">\s*Require all denied/.exec(regras)[1].replace("(?i:", "(?:"));
	for (const nome of ["ata.pdf", "dados.xlsx", "levelinstance-5_0.pdf", "levelinstance-5_0.png", "imageicon-5.pdf", "semextensao", "a.png.html", "pasta/a.png", ""]) {
		assert.ok(negados.test("/upload/" + nome), nome);
	}
	for (const nome of ["3f2a.png", "logo.jpeg", "brasao.svg", "imageicon-5", "-.png", "foto.avif"]) {
		assert.ok(!negados.test("/upload/" + nome), nome);
	}
});

test("o contêiner atende na porta das versões anteriores e aceita imagens de sites sem HTTPS", () => {
	assert.match(servidor, /^Listen 80$/m);
	assert.match(regras, /img-src 'self' data: http: https:;/);
});
