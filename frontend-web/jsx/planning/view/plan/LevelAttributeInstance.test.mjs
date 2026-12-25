import assert from "node:assert/strict";
import { test } from "node:test";
import { abrir } from "../../../../jsx_forrisco/core/util/tela.mjs";

const RESPONSAVEL = "org.forpdi.planning.attribute.types.ResponsibleField";
globalThis.EnvInfo = { company: null };

const DATA = "org.forpdi.planning.attribute.types.DateField";
const SELECAO = "org.forpdi.planning.attribute.types.SelectField";

/** Abre a edição de uma meta com um campo e envia o formulário, depois de "mudar". */
async function salvar(atributo, mudar = () => {}) {
	const tela = await abrir("jsx/planning/view/plan/LevelAttributeInstance.jsx", {
		location: { pathname: "/x" }, params: { id: 1, levelInstanceId: 5 }
	}, ["AttributeForm", "AttributeInput", "AttributeTypes"]);
	tela.store("Structure").responder("levelAttributeRetrieved", { data: {
		id: 5, name: "Meta", aggregate: false, closed: false, favoriteTotal: 0, parents: [], sons: { list: [] },
		plan: { id: 2, name: "Plano", begin: "01/01/2026", end: "31/12/2026", parent: { id: 1, name: "PDI" } },
		level: { id: 3, name: "Meta", goal: true, indicator: false, attributes: [{ id: 30, required: true, label: "Campo", ...atributo }] }
	} });
	tela.instancia.editingAttributes();
	mudar(tela.elemento.querySelector("select"));
	tela.enviar();
	const envio = tela.store("Structure").enviados.filter(pedido => pedido.data && pedido.data.levelInstance).pop();
	return envio && envio.data.levelInstance.level.attributes[0].attributeInstance.value;
}

const responsavel = value => ({ type: RESPONSAVEL, users: [{ id: 1, name: "Ana" }, { id: 2, name: "Bia" }], attributeInstance: { value } });

test("editar a meta não troca o responsável que saiu da instituição", async () => {
	assert.equal(await salvar(responsavel("7")), "7");
	assert.equal(await salvar(responsavel("2")), "2");
	assert.equal(await salvar(responsavel("7"), lista => { lista.value = "1"; }), "1");
});

test("sem responsável, a tela pede para escolher um", async () => {
	assert.equal(await salvar(responsavel(null)), undefined, "nada é enviado");
	assert.equal(await salvar({ ...responsavel(null), required: false }), null);
	assert.equal(await salvar({ ...responsavel(undefined), required: false }), null, "o servidor omite os valores nulos");
	assert.equal(await salvar(responsavel(undefined)), undefined);
	assert.equal(await salvar(responsavel(null), lista => { lista.value = "2"; }), "2");
});

test("uma opção que foi retirada do campo continua gravada", async () => {
	assert.equal(await salvar({ type: SELECAO, optionsField: [{ label: "Nova" }], attributeInstance: { value: "Antiga" } }), "Antiga");
});

test("uma data que nunca foi preenchida abre em branco", async () => {
	const tela = await abrir("jsx/planning/view/plan/LevelAttributeInstance.jsx", {
		location: { pathname: "/x" }, params: { id: 1, levelInstanceId: 5 }
	}, ["AttributeTypes"]);
	const campo = value => tela.instancia.getFields({ data: { name: "Meta", level: { attributes: [
		{ id: 30, type: DATA, label: "Início", beginField: true, attributeInstance: { value } }] } } })[1].value;
	assert.equal(campo(undefined), "");
	assert.equal(campo("01/02/2026"), "01/02/2026");
});

/** Abre a edição de um nível com estes campos, com os componentes de verdade. */
async function editar(...attributes) {
	const tela = await abrir("jsx/planning/view/plan/LevelAttributeInstance.jsx", {
		location: { pathname: "/x" }, params: { id: 1, levelInstanceId: 5 }
	}, ["AttributeForm", "AttributeInput", "AttributeTypes", "TableField", "ScheduleField"]);
	tela.store("Structure").responder("levelAttributeRetrieved", { data: {
		id: 5, name: "Eixo", aggregate: false, closed: false, favoriteTotal: 0, parents: [], sons: { list: [] },
		plan: { id: 2, name: "Plano", begin: "01/01/2026", end: "31/12/2026", parent: { id: 1, name: "PDI" } },
		level: { id: 3, name: "Eixo", goal: false, indicator: false, attributes }
	} });
	tela.instancia.editingAttributes();
	tela.salvo = () => {
		tela.enviar();
		const envio = tela.store("Structure").enviados.filter(pedido => pedido.data && pedido.data.levelInstance).pop();
		return envio && envio.data.levelInstance.level.attributes.map(({ id, attributeInstance }) => [id, attributeInstance.value]);
	};
	return tela;
}

const TIPO = "org.forpdi.planning.attribute.types.";

test("um nível com tabela ou plano de metas sem dados abre e pode ser salvo", async () => {
	const tela = await editar({ id: 30, label: "Tabela", type: TIPO + "TableField" }, { id: 31, label: "Cronograma", type: TIPO + "ScheduleField" },
		{ id: 32, label: "Plano", type: TIPO + "SelectPlan" }, { id: 33, label: "Texto", type: TIPO + "TextField", attributeInstance: { value: "x" } });
	assert.deepEqual(tela.salvo(), [[32, null], [33, "x"]]);
});

test("o aviso de campo obrigatório aparece no próprio campo", async () => {
	const texto = (id, value) => ({ id, label: "Texto " + id, required: true, type: TIPO + "TextField", attributeInstance: { value } });
	const tela = await editar({ id: 30, label: "Orçamento", type: TIPO + "BudgetField", budgets: [] }, texto(31, "x"), texto(32, ""), texto(33, "z"));
	assert.equal(tela.salvo(), undefined);
	const campos = tela.instancia.refs.levelForm.refs;
	assert.deepEqual([1, 2, 3].map(posicao => campos["attribute" + posicao].refs.formAlertError.textContent !== ""), [false, true, false]);
});

test("um fim antes do início é recusado em qualquer ordem dos campos", async () => {
	const data = (id, label, value) => ({ id, label, type: TIPO + "DateField", [label === "Fim" ? "endField" : "beginField"]: true, attributeInstance: { value } });
	for (const [inicio, fim, aceito] of [["31/10/2026", "01/03/2026", false], ["01/03/2026", "31/10/2026", true]]) {
		for (const campos of [[data(30, "Fim", fim), data(31, "Início", inicio)], [data(31, "Início", inicio), data(30, "Fim", fim)]]) {
			const tela = await editar(...campos);
			assert.equal(!!tela.salvo(), aceito);
			const avisos = [...tela.elemento.querySelectorAll(".formAlertError")].map(aviso => aviso.textContent).filter(texto => texto);
			assert.deepEqual(avisos, aceito ? [] : ["label.dateBeginAfterDateEnd"]);
		}
	}
});

test("os avisos de limites aparecem nos campos certos, mesmo depois de um orçamento", async () => {
	const numero = (id, label, value, tipo) => ({ id, label, type: TIPO + "NumberField", [tipo]: true, attributeInstance: { value, valueAsNumber: Number(value) } });
	const tela = await editar({ id: 30, label: "Orçamento", type: TIPO + "BudgetField", budgets: [] },
		numero(31, "Esperado", "10", "expectedField"), numero(32, "Mínimo", "20", "minimumField"), numero(33, "Máximo", "30", "maximumField"));
	assert.equal(tela.salvo(), undefined);
	const campos = tela.instancia.refs.levelForm.refs;
	assert.deepEqual([1, 2, 3].map(posicao => campos["attribute" + posicao].refs.formAlertError.textContent), ["label.expectedCantBeLessThanMin", "", ""]);
});

test("uma data escolhida e cancelada não volta no próximo salvar", async () => {
	const tela = await editar({ id: 30, label: "Início", type: TIPO + "DateField", beginField: true, attributeInstance: { value: "01/02/2026" } });
	tela.instancia.onChangeBegin({ format: () => "05/02/2026" });
	assert.deepEqual(tela.salvo(), [[30, "05/02/2026"]]);
	tela.instancia.onCancel();
	tela.instancia.editingAttributes();
	assert.deepEqual(tela.salvo(), [[30, "01/02/2026"]]);
});

test("a resposta atrasada do nível aberto antes não aparece neste", async () => {
	const tela = await abrir("jsx/planning/view/plan/LevelAttributeInstance.jsx", { location: { pathname: "/x" }, params: { id: 1, levelInstanceId: "6" } });
	const resposta = id => ({ data: { id, name: "Nível " + id, aggregate: false, parents: [], sons: { list: [] },
		plan: { id: 2, name: "Plano", begin: "01/01/2026", end: "31/12/2026", parent: { id: 1, name: "PDI" } }, level: { id: 3, name: "Eixo", attributes: [] } } });
	const abas = [];
	tela.instancia.context.tabPanel.addTab = (caminho, titulo) => abas.push(titulo);
	for (const id of [6, 5]) {
		tela.store("Structure").responder("levelAttributeRetrieved", resposta(id));
		assert.equal(tela.instancia.state.subTitle, "Nível 6");
	}
	assert.deepEqual(abas, ["Nível 6"]);
});

test("as linhas novas de cronogramas e tabelas levam o nível em que foram criadas", async () => {
	const tela = await abrir("jsx/planning/view/plan/LevelAttributeInstance.jsx", {
		location: { pathname: "/x" }, params: { id: 1, levelInstanceId: 5 }
	}, ["AttributeTypes"]);
	tela.instancia.saveInstanceSchedule({ description: "a", scheduleId: 8, begin: "01/02/2026", end: "02/02/2026", scheduleValues: [] });
	tela.instancia.saveInstanceTable({ tableFieldsId: 9, tableValues: [] });
	assert.equal(tela.store("Schedule").enviados.at(-1).data.levelInstanceId, 5);
	assert.equal(tela.store("TableFields").enviados.at(-1).data.levelInstanceId, 5);
});
