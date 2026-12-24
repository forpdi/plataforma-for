import assert from "node:assert/strict";
import { readFileSync, readdirSync } from "node:fs";
import { test } from "node:test";
import babel from "@babel/core";

const raiz = new URL("../../../", import.meta.url).pathname;
const telas = ["jsx", "jsx_forrisco"].flatMap(pasta => readdirSync(raiz + pasta, { recursive: true })
	.filter(nome => nome.endsWith(".jsx")).map(nome => pasta + "/" + nome));

/**
 * Um ouvinte sem dono continua depois que a tela fecha: repete avisos, fecha abas e muda de página por uma tela
 * que não existe mais. Cada registro abre uma tela nova, então eles se acumulariam a cada navegação.
 */
test("todo ouvinte de uma store sai com a tela que o criou", () => {
	const soltos = [];
	let conferidos = 0;
	for (const nome of telas) {
		const codigo = readFileSync(raiz + nome, "utf8");
		const removidas = new Set([...codigo.matchAll(/(\w+)\.off\(\s*null\s*,\s*null\s*,\s*this\s*\)/g)].map(([, store]) => store));
		babel.traverse(babel.parseSync(codigo, { filename: raiz + nome }), {
			CallExpression({ node }) {
				const { object, property } = node.callee;
				if (object && property.name === "on" && /(Store|Session)$/.test(object.name)) {
					conferidos++;
					if (node.arguments.length < 3 || !removidas.has(object.name)) {
						soltos.push(nome + ":" + node.loc.start.line);
					}
				}
			}
		});
	}
	assert.ok(conferidos > 300, conferidos + " ouvintes conferidos");
	assert.deepEqual(soltos, []);
});
