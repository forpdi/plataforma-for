import assert from "node:assert/strict";
import { test } from "node:test";
import tipos from "../../../jsx/planning/enum/AttributeTypes.json" with { type: "json" };
import { editedField } from "./itemField.js";
import { abrir } from "./tela.mjs";

const VISOES = "jsx_forrisco/planning/view/";
const CAMPOS = [
	{ name: "Texto", description: "<p>antes</p>", isText: true, fileLink: null },
	{ name: "A", description: "a.pdf", isText: false, fileLink: "/api/file/1" },
	{ name: "B", description: "b.pdf", isText: false, fileLink: "/api/file/2" }
];
const [TEXTO, A, B] = CAMPOS;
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

	test(nome + ": renomear um anexo mantém o arquivo e o nome dele", async () => {
		const tela = await naEdicao();
		tela.editar("B");
		tela.renomear("B", "Novo");
		tela.confirmar("B");
		assert.deepEqual(resumo(tela.salvar()), [TEXTO, A, { ...B, name: "Novo" }]);
	});

	test(nome + ": trocar o arquivo de um campo e excluí-lo não afeta o seguinte", async () => {
		const tela = await naEdicao();
		tela.editar("A");
		tela.anexar("A", 3, "c.pdf");
		tela.confirmar("A");
		tela.excluir("A");
		tela.editar("B");
		tela.renomear("B", "Novo");
		tela.confirmar("B");
		assert.deepEqual(resumo(tela.salvar()), [TEXTO, { ...B, name: "Novo" }]);
	});

	test(nome + ": excluir outro campo durante a edição não perde o arquivo enviado", async () => {
		const tela = await naEdicao();
		tela.editar("A");
		tela.renomear("A", "Novo");
		tela.anexar("A", 3, "c.pdf");
		tela.excluir("Texto");
		tela.confirmar("A");
		assert.deepEqual(resumo(tela.salvar()), [{ ...A, name: "Novo", description: "c.pdf", fileLink: "/api/file/3" }, B]);
	});

	test(nome + ": editar um texto e excluí-lo não transforma o anexo seguinte em texto", async () => {
		const tela = await naEdicao();
		tela.editar("Texto");
		tela.confirmar("Texto");
		tela.excluir("Texto");
		tela.editar("A");
		tela.confirmar("A");
		assert.deepEqual(resumo(tela.salvar()), [A, B]);
	});

	test(nome + ": o texto editado e o arquivo trocado são enviados", async () => {
		const tela = await naEdicao();
		tela.editar("Texto");
		tela.escrever("Texto", "<p>depois</p>");
		tela.confirmar("Texto");
		tela.editar("A");
		tela.anexar("A", 3, "c.pdf");
		tela.confirmar("A");
		assert.deepEqual(resumo(tela.salvar()), [{ ...TEXTO, description: "<p>depois</p>" },
			{ ...A, description: "c.pdf", fileLink: "/api/file/3" }, B]);
	});

	test(nome + ": desistir da troca de arquivo mantém o anterior", async () => {
		const tela = await naEdicao();
		tela.editar("A");
		tela.anexar("A", 3, "c.pdf");
		tela.desistir("A");
		tela.editar("A");
		tela.confirmar("A");
		assert.deepEqual(resumo(tela.salvar()), CAMPOS);
	});

	test(nome + ": cancelar a edição descarta exclusões e trocas", async () => {
		const tela = await naEdicao();
		tela.excluir("B");
		tela.editar("A");
		tela.anexar("A", 3, "c.pdf");
		tela.confirmar("A");
		tela.cancelar();
		tela.alterar();
		assert.deepEqual(resumo(tela.salvar()), CAMPOS);
	});

	test(nome + ": trocar o tipo para anexo sem enviar arquivo é recusado", async () => {
		const tela = await naEdicao();
		tela.editar("Texto");
		tela.mudarTipo("Texto", tipos.ATTACHMENT_FIELD);
		tela.confirmar("Texto");
		assert.deepEqual(tela.avisos, ["label.error.file"]);
	});
}

test("um anexo antigo sem descrição usa o título do campo", () => {
	assert.deepEqual(editedField({ isText: false, description: null, fileLink: "/api/file/1" }, { isText: false, name: "Ata" }, null),
		{ isText: false, description: "Ata", fileLink: "/api/file/1" });
});
