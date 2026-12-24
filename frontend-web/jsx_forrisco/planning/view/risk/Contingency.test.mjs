import assert from "node:assert/strict";
import { test } from "node:test";
import { abrir } from "../../../core/util/tela.mjs";

const PESSOAS = [{ id: 7, name: "Ana" }, { id: 8, name: "Bia" }];
const SAIU = { id: 99, name: "Carla" };

async function editar() {
	const tela = await abrir("jsx_forrisco/planning/view/risk/Contingency.jsx", { risk: { id: 1 } }, ["VerticalInput"]);
	tela.store("User").responder("retrieve-user", { data: PESSOAS });
	tela.store("Risk").responder("contingencyListed", { data: [{ id: 5, action: "Ação", user: SAIU }], total: 1 });
	tela.instancia.enableUpdateMode(0);
	return tela;
}
const lista = tela => tela.elemento.querySelector("select[name=new-contingency-user]");
const enviado = tela => {
	tela.instancia.updateContingency();
	return tela.store("Risk").enviados.pop().data.contingency.user;
};

test("quem saiu da instituição continua responsável até alguém escolher outra pessoa", async () => {
	const tela = await editar();
	assert.equal(lista(tela).value, SAIU.name);
	assert.deepEqual(enviado(tela), SAIU);
});

test("a pessoa enviada é a escolhida, mesmo com a opção a mais", async () => {
	for (const [posicao, pessoa] of PESSOAS.entries()) {
		const tela = await editar();
		lista(tela).selectedIndex = posicao;
		assert.equal(lista(tela).value, pessoa.name);
		tela.instancia.userChangeHandler({ target: lista(tela) });
		assert.deepEqual(enviado(tela), pessoa);
	}
});
