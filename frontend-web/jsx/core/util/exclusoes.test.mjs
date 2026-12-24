import assert from "node:assert/strict";
import { readFileSync, readdirSync } from "node:fs";
import { test } from "node:test";
import babel from "@babel/core";

const raiz = new URL("../../../", import.meta.url).pathname;
const telas = ["jsx", "jsx_forrisco"].flatMap(pasta => readdirSync(raiz + pasta, { recursive: true })
	.filter(nome => nome.endsWith(".jsx")).map(nome => pasta + "/" + nome));

/** Toda exclusão passa pela janela de confirmação, na própria chamada ou no método que só ela chama. */
test("toda exclusão pede confirmação", () => {
	const diretas = [];
	let conferidas = 0;
	for (const nome of telas.filter(nome => !nome.includes("/store/"))) {
		const codigo = readFileSync(raiz + nome, "utf8");
		const confirmada = caminho => !!caminho.findParent(pai => pai.isCallExpression() && /^Modal\.\w*[cC]onfirm/.test(codigo.slice(pai.node.start, pai.node.end)));
		babel.traverse(babel.parseSync(codigo, { filename: raiz + nome }), {
			MemberExpression(caminho) {
				const acao = caminho.node.property.name || "";
				if (!/^ACTION_\w*(DELETE|REMOVE|DESTROY)/.test(acao) || acao === "ACTION_REMOVE_FAVORITE") {
					return;
				}
				conferidas++;
				const metodo = caminho.findParent(pai => pai.isObjectMethod());
				let chamadas = 0;
				let soltas = 0;
				metodo.parentPath.traverse({
					MemberExpression(uso) {
						if (uso.node.object.type === "ThisExpression" && uso.node.property.name === metodo.node.key.name) {
							chamadas++;
							soltas += confirmada(uso) ? 0 : 1;
						}
					}
				});
				if (!confirmada(caminho) && (chamadas === 0 || soltas > 0)) {
					diretas.push(nome + ":" + caminho.node.loc.start.line);
				}
			}
		});
	}
	assert.ok(conferidas > 20, conferidas + " exclusões conferidas");
	assert.deepEqual(diretas, []);
});
