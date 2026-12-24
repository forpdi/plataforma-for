import assert from "node:assert/strict";
import { test } from "node:test";
import { abrir } from "./tela.mjs";

const VISOES = "jsx_forrisco/planning/view/";
const CAMPOS = [
	{ name: "Texto", description: "<p>antes</p>", isText: true, fileLink: null },
	{ name: "A", description: "a.pdf", isText: false, fileLink: "/api/file/1" },
	{ name: "B", description: "b.pdf", isText: false, fileLink: "/api/file/2" }
];
const local = { location: { pathname: "/x" }, route: { path: "x" } };
const copia = () => CAMPOS.map(campo => ({ ...campo }));

/** Cada tela, com o que o servidor responde ao abrir e o que ela envia ao salvar. */
const TELAS = {
	"item da política": async () => {
		const tela = await abrir(VISOES + "policy/item/ItemRegister.jsx", { ...local, params: { policyId: 1, itemId: 5 } });
		tela.store("Item").responder("retrieveItem", { attributes: { id: 5, name: "Item", fieldItem: copia(), policy: { name: "Política" } } });
		tela.alterar = () => tela.instancia.changeVizualization();
		tela.cancelar = () => tela.instancia.onCancel();
		tela.salvar = () => {
			tela.instancia.onSubmit();
			return tela.store("Item").enviados.pop().data.fieldItem.map(campo => ({ ...campo, name: campo.value }));
		};
		return tela;
	},
	"subitem da política": async () => {
		const tela = await abrir(VISOES + "policy/item/SubItemRegister.jsx", { ...local, params: { policyId: 1, itemId: 5, subitemId: 6 } });
		tela.store("Item").responder("retrieveItem", { attributes: { id: 5, name: "Item", policy: { name: "Política" } } });
		tela.store("Item").responder("retrieveSubitem", { data: { id: 6, name: "Subitem", fieldSubItem: copia() } });
		tela.alterar = () => tela.instancia.changeVizualization();
		tela.cancelar = () => tela.instancia.onCancel();
		tela.salvar = () => {
			tela.instancia.onSubmit();
			return tela.store("Item").enviados.pop().data.fieldSubItem.map(campo => ({ ...campo, name: campo.value }));
		};
		return tela;
	},
	"item do plano de risco": () => doPlano("DetailPlanRiskItem", "detailItem", "planRiskItem", "planRiskItemField"),
	"subitem do plano de risco": () => doPlano("subitem/DetailPlanRiskSubItem", "detailSubItem", "planRiskSubItem", "planRiskSubItemField")
};

async function doPlano(arquivo, evento, item, campos) {
	const tela = await abrir(VISOES + "plan/item/" + arquivo + ".jsx", { ...local, params: { planRiskId: 1, itemId: 5, subItemId: 6 } });
	tela.store("PlanRiskItem").responder("detailItem", { data: { id: 5, name: "Item", planRiskItemField: [] } });
	tela.store("PlanRiskItem").responder(evento, { data: { id: 5, name: "Item", [campos]: copia() } });
	tela.alterar = () => tela.instancia.onEdit();
	tela.cancelar = () => tela.instancia.offEdit();
	const clicarEmSalvar = tela.salvar;
	tela.salvar = () => {
		clicarEmSalvar();
		return tela.store("PlanRiskItem").enviados.pop().data[item][campos];
	};
	return tela;
}

const resumo = campos => campos.map(({ name, description, isText, fileLink }) => ({ name, description, isText, fileLink: fileLink || null }));

for (const [nome, abrirTela] of Object.entries(TELAS)) {
	const naEdicao = async () => {
		const tela = await abrirTela();
		tela.alterar();
		return tela;
	};

	test(nome + ": salvar sem mexer nos campos mantém tudo", async () => {
		assert.deepEqual(resumo((await naEdicao()).salvar()), CAMPOS);
	});
}
