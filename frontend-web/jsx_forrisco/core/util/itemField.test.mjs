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
let campos = CAMPOS;
const copia = () => campos.map(campo => ({ ...campo }));

/** Cada tela, com o que o servidor responde ao abrir e o que ela envia ao salvar. */
const TELAS = {
	"item da política": async () => {
		const tela = await abrir(VISOES + "policy/item/ItemRegister.jsx", { ...local, params: { policyId: 1, itemId: 5 } });
		tela.store("Item").responder("retrieveItem", { attributes: { id: 5, name: "Item", fieldItem: copia(), policy: { name: "Política" } } });
		tela.recusar = () => tela.store("Item").responder("itemUpdated", null);
		tela.aceitar = () => tela.store("Item").responder("itemUpdated", { data: { id: 5, name: "Outro", fieldItem: copia() } });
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
		tela.recusar = () => tela.store("Item").responder("subitemUpdated", null);
		tela.aceitar = () => tela.store("Item").responder("subitemUpdated", { data: { id: 6, name: "Outro" } });
		tela.store("Item").responder("retrieveSubitem", { data: { id: 6, name: "Subitem", fieldSubItem: copia() } });
		tela.alterar = () => tela.instancia.changeVizualization();
		tela.cancelar = () => tela.instancia.onCancel();
		tela.salvar = () => {
			tela.instancia.onSubmit();
			return tela.store("Item").enviados.pop().data.fieldSubItem.map(campo => ({ ...campo, name: campo.value }));
		};
		return tela;
	},
	"item do plano de risco": () => doPlano("DetailPlanRiskItem", "detailItem", "itemUpdated", "planRiskItem", "planRiskItemField"),
	"subitem do plano de risco": () => doPlano("subitem/DetailPlanRiskSubItem", "detailSubItem", "subitemUpdated", "planRiskSubItem", "planRiskSubItemField")
};

async function doPlano(arquivo, evento, salvo, item, lista) {
	const tela = await abrir(VISOES + "plan/item/" + arquivo + ".jsx", { ...local, params: { planRiskId: 1, itemId: 5, subItemId: 6 } });
	tela.store("PlanRiskItem").responder("detailItem", { data: { id: 5, name: "Item", planRiskItemField: [] } });
	tela.store("PlanRiskItem").responder(evento, { data: { id: 5, name: "Item", [lista]: copia() } });
	tela.alterar = () => tela.instancia.onEdit();
	tela.cancelar = () => tela.instancia.offEdit();
	const store = tela.store("PlanRiskItem");
	tela.recusar = () => store.responder(salvo, { responseJSON: { message: "recusado" } });
	tela.aceitar = () => {
		store.enviados.splice(0);
		store.responder(salvo, { data: { id: 5 } });
		assert.equal(store.enviados.length, 1, "Consulta o item salvo uma só vez");
		assert.equal(tela.textoDoLink(A.fileLink), A.description, "Volta para a visualização sem esperar a consulta");
		store.responder(evento, { data: { id: 5, name: "Outro", [lista]: copia() } });
	};
	const clicarEmSalvar = tela.salvar;
	tela.salvar = () => {
		clicarEmSalvar();
		return tela.store("PlanRiskItem").enviados.pop().data[item][lista];
	};
	return tela;
}

const resumo = campos => campos.map(({ name, description, isText, fileLink }) => ({ name, description, isText: !!isText, fileLink: fileLink || null }));

for (const [nome, abrirTela] of Object.entries(TELAS)) {
	const naEdicao = async () => {
		const tela = await abrirTela();
		tela.alterar();
		return tela;
	};

	test(nome + ": salvar sem mexer nos campos mantém tudo", async () => {
		assert.deepEqual(resumo((await naEdicao()).salvar()), CAMPOS);
	});

	// O plano de risco mostra em outro trecho da tela os campos sem tipo e sem arquivo.
	for (const isText of nome.includes("plano de risco") ? [true, false] : [true]) test(nome + ": o texto de um campo aparece sem as marcas e sem ser lido como seletor, isText=" + isText, async () => {
		campos = [{ ...TEXTO, isText, description: "<p>Meta <b>1</b> &amp; 2</p>" }, { ...TEXTO, isText, name: "Simples", description: "Meta: 100% (até 2027)" }];
		try {
			const tela = await naEdicao();
			assert.deepEqual([...tela.elemento.querySelectorAll(".pdi-normal-text")].map(no => no.textContent.trim()),
				["Meta 1 & 2", "Meta: 100% (até 2027)"]);
		} finally {
			campos = CAMPOS;
		}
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

	test(nome + ": esvaziar um texto não tira o campo da tela", async () => {
		const tela = await naEdicao();
		tela.editar("Texto");
		tela.escrever("Texto", "");
		tela.confirmar("Texto");
		tela.editar("Texto");
		tela.escrever("Texto", "<p>depois</p>");
		tela.confirmar("Texto");
		assert.deepEqual(resumo(tela.salvar()), [{ ...TEXTO, description: "<p>depois</p>" }, A, B]);
	});

	test(nome + ": o link de um anexo sem descrição mostra o título do campo", async () => {
		campos = [TEXTO, { ...A, description: null }];
		try {
			const tela = await abrirTela();
			assert.equal(tela.textoDoLink(A.fileLink), "A");
			tela.alterar();
			assert.equal(tela.textoDoLink(A.fileLink), "A");
		} finally {
			campos = CAMPOS;
		}
	});

	test(nome + ": erro do servidor ao salvar avisa e mantém o que foi digitado", async () => {
		const tela = await naEdicao();
		tela.intitular("Outro");
		tela.editar("B");
		tela.renomear("B", "Novo");
		tela.confirmar("B");
		tela.salvar();
		tela.recusar();
		assert.equal(tela.avisos.length, 1);
		assert.deepEqual(tela.sucessos, []);
		assert.equal(tela.elemento.querySelector("#field-description").value, "Outro");
		assert.deepEqual(resumo(tela.salvar()), [TEXTO, A, { ...B, name: "Novo" }]);
	});

	test(nome + ": salvar várias vezes avisa uma vez em cada", async () => {
		const tela = await naEdicao();
		for (let vez = 1; vez <= 3; vez++) {
			assert.deepEqual(resumo(tela.salvar()), CAMPOS);
			tela.aceitar();
			assert.equal(tela.sucessos.length, vez);
			assert.equal(tela.elemento.querySelector("form"), null, "Volta para a visualização");
			tela.alterar();
		}
	});

	test(nome + ": trocar o tipo para anexo sem enviar arquivo é recusado", async () => {
		const tela = await naEdicao();
		tela.editar("Texto");
		tela.mudarTipo("Texto", tipos.ATTACHMENT_FIELD);
		tela.confirmar("Texto");
		assert.deepEqual(tela.avisos, ["label.error.file"]);
	});
}

/** Cada tela de cadastro, com o que ela envia ao salvar. */
const CADASTROS = {
	"item da política": () => cadastroDaPolitica("ItemRegister", { policyId: 1 }, "newItem"),
	"subitem da política": () => cadastroDaPolitica("SubItemRegister", { policyId: 1, itemId: 5 }, "newSubItem"),
	"item do plano de risco": () => cadastroDoPlano("PlanRiskRegistryItem", "itemSaved", "planRiskItemField"),
	"subitem do plano de risco": () => cadastroDoPlano("subitem/PlanRiskRegistrySubItem", "subItemSaved", "planRiskSubItemField")
};

async function cadastroDaPolitica(arquivo, params, evento) {
	const tela = await abrir(VISOES + "policy/item/" + arquivo + ".jsx", { ...local, params });
	const store = tela.store("Item");
	store.responder("retrieveItem", { attributes: { id: 5, name: "Item" } });
	if (arquivo === "ItemRegister") { // no cadastro, não há item carregado
		tela.instancia.setState({ itemModel: null, vizualization: false });
	}
	tela.novoCampo = () => tela.instancia.tweakNewField();
	tela.recusar = () => store.responder(evento, { responseJSON: { message: "recusado" } });
	tela.enviados = store.enviados;
	tela.salvar = () => {
		tela.elemento.querySelector("#field-description").value = "Novo";
		tela.instancia.onSubmit();
		const { fieldItem, fieldSubItem } = store.enviados.at(-1).data;
		return (fieldItem || fieldSubItem).map(campo => ({ ...campo, name: campo.value }));
	};
	return tela;
}

async function cadastroDoPlano(arquivo, evento, lista) {
	const tela = await abrir(VISOES + "plan/item/" + arquivo + ".jsx", { ...local, params: { planRiskId: 1, itemId: 5 } });
	tela.recusar = () => tela.store("PlanRiskItem").responder(evento, { responseJSON: { message: "recusado" } });
	tela.aceitar = () => tela.store("PlanRiskItem").responder(evento, { data: { id: 9 } });
	tela.novoCampo = () => tela.instancia.toggleFields();
	tela.enviados = tela.store("PlanRiskItem").enviados;
	tela.salvar = () => {
		tela.elemento.querySelector("#field-description").value = "Novo";
		tela.enviar();
		return tela.enviados.at(-1).data[lista];
	};
	return tela;
}

for (const [nome, abrirTela] of Object.entries(CADASTROS)) {
	const comCampos = async () => {
		const tela = await abrirTela();
		for (const campo of CAMPOS) {
			tela.novoCampo();
			tela.renomear("", campo.name);
			tela.mudarTipo("", campo.isText ? tipos.TEXT_AREA_FIELD : tipos.ATTACHMENT_FIELD);
			campo.isText ? tela.escrever("", campo.description) : tela.anexar("", campo.fileLink.slice(-1), campo.description);
			tela.confirmar("");
		}
		return tela;
	};

	test("cadastro de " + nome + ": os campos são enviados como foram preenchidos", async () => {
		assert.deepEqual(resumo((await comCampos()).salvar()), CAMPOS);
	});

	test("cadastro de " + nome + ": excluir outro campo durante a edição não perde o arquivo enviado", async () => {
		const tela = await comCampos();
		tela.editar("A");
		tela.anexar("A", 3, "c.pdf");
		tela.excluir("Texto");
		tela.confirmar("A");
		assert.deepEqual(resumo(tela.salvar()), [{ ...A, description: "c.pdf", fileLink: "/api/file/3" }, B]);
	});

	test("cadastro de " + nome + ": trocar o arquivo de um campo e excluí-lo não afeta o seguinte", async () => {
		const tela = await comCampos();
		tela.editar("A");
		tela.anexar("A", 3, "c.pdf");
		tela.confirmar("A");
		tela.excluir("A");
		tela.editar("B");
		tela.confirmar("B");
		assert.deepEqual(resumo(tela.salvar()), [TEXTO, B]);
	});

	test("cadastro de " + nome + ": erro do servidor ao salvar avisa e mantém os campos", async () => {
		const tela = await comCampos();
		const enviados = tela.sucessos.length; // avisos de arquivo enviado
		tela.salvar();
		tela.recusar();
		assert.equal(tela.avisos.length, 1);
		assert.equal(tela.sucessos.length, enviados);
		assert.deepEqual(resumo(tela.salvar()), CAMPOS);
		if (tela.aceitar) {
			tela.aceitar();
			assert.equal(tela.sucessos.length, enviados + 1);
		}
	});

	test("cadastro de " + nome + ": dois cliques em Salvar criam um só item", async () => {
		const tela = await comCampos();
		tela.enviados.splice(0);
		tela.salvar();
		tela.salvar();
		assert.equal(tela.enviados.length, 1);
		tela.recusar();
		tela.salvar();
		assert.equal(tela.enviados.length, 2, "Depois de um erro, dá para tentar de novo");
	});

	test("cadastro de " + nome + ": campo de anexo sem arquivo é recusado", async () => {
		const tela = await abrirTela();
		tela.novoCampo();
		tela.renomear("", "Novo");
		tela.mudarTipo("", tipos.ATTACHMENT_FIELD);
		tela.confirmar("");
		assert.deepEqual(tela.avisos, ["label.error.file"]);
	});
}

for (const nome of ["item da política", "subitem da política"]) {
	test(nome + ": dois cliques em Salvar enviam uma só edição", async () => {
		const tela = await TELAS[nome]();
		tela.alterar();
		const { enviados } = tela.store("Item");
		enviados.splice(0);
		tela.instancia.onSubmit();
		tela.instancia.onSubmit();
		assert.equal(enviados.length, 1);
		tela.recusar();
		tela.instancia.onSubmit();
		assert.equal(enviados.length, 2, "Depois de um erro, dá para tentar de novo");
	});
}

for (const [nome, abrirTela] of [...Object.entries(TELAS), ...Object.entries(CADASTROS).map(([nome, tela]) => ["cadastro de " + nome, tela])]) {
	test(nome + ": a tela fechada deixa de ouvir as stores", async () => {
		const tela = await abrirTela();
		if (tela.alterar) {
			tela.alterar();
		}
		assert.ok(tela.stores().some(store => store.quantosOuvem() > 0));
		tela.fechar();
		assert.deepEqual(tela.stores().map(store => store.quantosOuvem()).filter(Boolean), []);
	});
}

test("um anexo antigo sem descrição usa o título do campo", () => {
	assert.deepEqual(editedField({ isText: false, description: null, fileLink: "/api/file/1" }, { isText: false, name: "Ata" }, null),
		{ isText: false, description: "Ata", fileLink: "/api/file/1" });
});
