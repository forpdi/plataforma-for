import assert from "node:assert/strict";
import { test } from "node:test";
import { abrir } from "../../../core/util/tela.mjs";

const GRAUS = [{ level: "Baixo", color: 4 }, { level: "Moderado", color: 2 }, { level: "Alto", color: 0 }];
const POLITICA = {
	id: 1, name: "Política", description: "Descrição", validityBegin: null, validityEnd: null, nline: 2, ncolumn: 2,
	probability: "[Baixa][Alta]", impact: "[Menor][Maior]",
	matrix: "[0,0]Baixa;[0,1]Baixo;[0,2]Alto;[1,0]Alta;[1,1]Moderado;[1,2]Alto;[2,1]Menor;[2,2]Maior",
	PIDescriptions: JSON.stringify({ PIDescriptions: {
		pdescriptions: [{ value: "Baixa", description: "pouco" }, { value: "Alta", description: "muito" }],
		idescriptions: [{ value: "Menor", description: "pouco" }, { value: "Maior", description: "muito" }] } })
};

async function editar(mudar = () => {}) {
	const tela = await abrir("jsx_forrisco/planning/view/policy/PolicyEdit.jsx", {
		location: { pathname: "/x" }, params: { policyId: 1 }, route: {}
	}, ["VerticalInput", "HorizontalInput"]);
	tela.store("Policy").responder("findpolicy", { data: POLITICA });
	tela.store("Policy").responder("retrieverisklevel", { data: GRAUS });
	const campo = nome => tela.elemento.querySelector("[id='field-" + nome + "']");
	mudar(campo);
	tela.instancia.onChange(); // como ao digitar em um dos campos: a matriz some até ser gerada de novo
	tela.instancia.generateMatrix();
	tela.instancia.forceUpdate();
	tela.enviar();
	const pedido = tela.store("Policy").enviados.filter(e => e.data && e.data.matrix !== undefined).pop();
	return { enviado: pedido && pedido.data, campo, tela };
}

test("salvar a política sem mudar nada mantém a matriz", async () => {
	const { enviado } = await editar();
	assert.equal(enviado.matrix, POLITICA.matrix);
	assert.equal(enviado.probability, POLITICA.probability);
	assert.equal(enviado.impact, POLITICA.impact);
});

test("o que foi renomeado precisa ser escolhido de novo na matriz", async () => {
	for (const [nome, para, celula] of [["risk_level_3", "Crítico", "[0,2]"], ["impact_1", "Leve", "[2,1]"], ["probability_1", "Rara", "[0,0]"]]) {
		const { enviado, campo } = await editar(buscar => { buscar(nome).value = para; });
		assert.equal(campo(celula).value, "", nome);
		assert.equal(enviado, undefined, "a política não é enviada");
	}
});

test("espaços em volta dos nomes não chegam à matriz", async () => {
	const { enviado } = await editar(buscar => {
		buscar("risk_level_1").value = " Baixo ";
		buscar("impact_1").value = "Menor\t";
		buscar("probability_2").value = String.fromCharCode(160) + "Alta";
	});
	assert.equal(enviado.matrix, POLITICA.matrix);
	assert.equal(enviado.impact, POLITICA.impact);
	assert.deepEqual(enviado.risk_level[0], ["Baixo", "Moderado", "Alto"]);
});

test("a matriz de uma política antiga, com espaços nos nomes, abre com a cor de cada grau", async () => {
	const tela = await abrir("jsx_forrisco/planning/view/policy/PolicyEdit.jsx", {
		location: { pathname: "/x" }, params: { policyId: 1 }, route: {}
	}, ["VerticalInput", "HorizontalInput"]);
	tela.store("Policy").responder("findpolicy", { data: { ...POLITICA, matrix: POLITICA.matrix.replaceAll("]", "] ") } });
	tela.store("Policy").responder("retrieverisklevel", { data: GRAUS.map(grau => ({ ...grau, level: grau.level + " " })) });
	assert.deepEqual([...tela.elemento.querySelectorAll(".Quadro")].map(celula => celula.className.split(" ")[0]),
		["Verde", "Vermelho", "Amarelo", "Vermelho"]);
});

test("excluir um grau esconde a matriz, para que as células dele sejam escolhidas de novo", async () => {
	const { campo, tela } = await editar();
	assert.ok(campo("[0,1]"));
	tela.instancia.deleteGrauRisco(1);
	assert.equal(tela.instancia.state.hide, true);
	tela.instancia.generateMatrix();
	tela.instancia.forceUpdate();
	assert.equal(campo("[0,1]").value, "", "era Baixo, que foi excluído");
	assert.equal(campo("[1,1]").value, "Moderado");
	assert.equal(campo("[0,2]").value, "Alto");
});
