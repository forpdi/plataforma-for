import assert from "node:assert/strict";
import { globSync, readFileSync } from "node:fs";
import { test } from "node:test";
import { abrir } from "./tela.mjs";

const TITULO = "Plano A & B #1 + 100%";
const AUTOR = "Zé & Cia. #2";
const lista = [{ id: 7, name: "x" }, { id: 8, name: "y" }];

/** Cada tela, com o que ela consulta ao montar o endereço do relatório. */
const TELAS = {
	"planning/widget/policy/PolicyTree": { props: { policyId: 5 }, state: { rootSections: lista, rootSubsections: [] } },
	"planning/widget/planrisk/PlanRiskTree": { props: { planRisk: { id: 5 } }, state: { treeItens: lista, allSubItens: [] } },
	"planning/widget/unit/UnitTree": { props: {}, state: { treeItensUnit: lista, treeItensSubunit: [] } },
	"dashboard/view/DashboardPanel": { props: {}, state: { itens: lista.slice(1), plans: [{ id: 5 }], selectedPlan: 0 } }
};

for (const [tela, dono] of Object.entries(TELAS)) {
	test(tela + ": o título e o autor do relatório chegam inteiros ao servidor", async () => {
		const Tela = await abrir("jsx_forrisco/" + tela + ".jsx", null);
		const pagina = document.createElement("div");
		pagina.innerHTML = "<input id='documentTitle'><input id='documentAuthor'><p id='paramError'></p>"
			+ "<input type='checkbox' checked id='checkbox-item-0'><input type='checkbox' checked id='checkbox-unit-0'>";
		document.body.append(pagina);
		document.getElementById("documentTitle").value = TITULO;
		document.getElementById("documentAuthor").value = AUTOR;
		let endereco;
		window.open = url => { endereco = new URL(url, "http://localhost/"); };
		try {
			Tela.prototype.visualization.call(dono, true);
		} finally {
			pagina.remove();
		}
		assert.equal(endereco.hash, "");
		assert.equal(endereco.searchParams.get("title"), TITULO);
		assert.equal(endereco.searchParams.get("author"), AUTOR);
		assert.equal(endereco.searchParams.get("pre"), "true");
	});
}

test("os níveis de risco escolhidos no painel chegam inteiros ao servidor", async () => {
	const Tela = await abrir("jsx_forrisco/dashboard/view/DashboardPanel.jsx", null);
	const nomes = ["Riscos - Alto & Crítico Ameaças", "Riscos - Nível #1+ Oportunidades", "Riscos em dia"];
	const pagina = document.createElement("div");
	pagina.innerHTML = "<input id='documentTitle' value='a'><input id='documentAuthor' value='b'><p id='paramError'></p>"
		+ nomes.map((nome, i) => "<input type='checkbox' checked id='checkbox-item-" + i + "'>").join("");
	document.body.append(pagina);
	let endereco;
	window.open = url => { endereco = new URL(url, "http://localhost/"); };
	try {
		Tela.prototype.visualization.call({ props: {}, state: { itens: nomes.map(name => ({ name })), plans: [{ id: 5 }], selectedPlan: 0 } }, true);
	} finally {
		pagina.remove();
	}
	assert.deepEqual(endereco.searchParams.get("selecao").split(","), nomes);
});

test("nenhuma tela põe o título ou o autor no endereço sem codificar", () => {
	const telas = globSync("{jsx,jsx_forrisco}/**/*.jsx").map(arquivo => [arquivo, readFileSync(arquivo, "utf8")])
		.filter(([, codigo]) => /[?&]title=/.test(codigo));
	assert.equal(telas.length, 5);
	for (const [arquivo, codigo] of telas) {
		assert.doesNotMatch(codigo, /[?&](title|author)=(["']\s*\+\s*|\$\{)(?!\s|encodeURIComponent\()/, arquivo);
	}
});
