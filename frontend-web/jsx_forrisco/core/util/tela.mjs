/**
 * Executa uma tela nos testes, sem navegador nem servidor. A própria tela e os componentes de
 * campo são os de verdade; os demais módulos do projeto são trocados por versões vazias.
 */
import { existsSync, readFileSync } from "node:fs";
import { createRequire } from "node:module";
import path from "node:path";
import babel from "@babel/core";
import { JSDOM } from "jsdom";

const raiz = path.resolve(import.meta.dirname, "../../..");
const requerer = createRequire(import.meta.url);
const DE_VERDADE = /\/(FieldItemInput|PlanRiskItemField|EditPlanRiskItem|EditPlanRiskSubItem|Validation|itemField|string|currentOption|dateField)$/;

const { window } = new JSDOM("<div id='tela'></div>", { url: "http://localhost/" });
Object.assign(globalThis, { window, document: window.document, FormData: window.FormData, BACKEND_URL: "/api/" });
// O jsdom não oferece os campos como propriedades do formulário, como fazem os navegadores.
Object.setPrototypeOf(window.HTMLFormElement.prototype, new Proxy(window.HTMLElement.prototype, {
	get: (alvo, nome, formulario) => typeof nome === "string" && nome.startsWith("field-")
		? formulario.querySelector("[id='" + nome + "']") || undefined : Reflect.get(alvo, nome, formulario)
}));
const React = requerer("react");
const ReactDOM = requerer("react-dom");
const { Simulate } = requerer("react-dom/test-utils");
requerer("jquery").fn.daterangepicker = () => {}; // o calendário não é aberto nos testes
const { htmlToText } = await import("../../../jsx/core/util/Html.js"); // depende do window acima

/** Uma store que guarda o que a tela enviou e entrega as respostas do teste. */
function criarStore() {
	const ouvintes = [];
	const store = {
		get() {},
		enviados: [],
		on: (evento, funcao, dono) => ouvintes.push({ evento, funcao, dono }),
		off: (evento, funcao, dono) => ouvintes.splice(0, ouvintes.length, ...ouvintes.filter(o => o.dono !== dono)),
		dispatch: pedido => store.enviados.push(pedido),
		quantosOuvem: () => ouvintes.length,
		responder: (evento, dados) => ouvintes.filter(o => o.evento.split(" ").includes(evento)).forEach(o => o.funcao.call(o.dono, dados))
	};
	return new Proxy(store, { get: (alvo, nome) => alvo[nome] || (/^ACTION_/.test(String(nome)) ? nome : undefined) });
}

/** A janela de confirmação responde na hora: sim, a menos que o teste tenha chamado "negar". */
const perguntar = (confirmar, texto) => {
	Modal.perguntas.push(texto);
	Modal.aceita && confirmar();
};
const Modal = {
	perguntas: [],
	aceita: true,
	enviado: null,
	limite: null,
	hide() {},
	alert(fechar) { fechar(); },
	GraphHistory: () => null,
	confirmCustom: perguntar,
	confirmCancelCustom: perguntar,
	deleteConfirm: perguntar,
	uploadFile(...argumentos) { Modal.limite = argumentos[9]; argumentos[6]({ data: Modal.enviado }); }
};
const EditorDeTexto = React.createClass({
	getInitialState() { return { value: this.props.defaultValue }; },
	render() {
		return React.createElement("textarea", { value: this.state.value || "", onChange: e => this.setState({ value: e.target.value }) });
	}
});
const Titulo = ({ fieldDef }) => React.createElement("input", { id: "field-" + fieldDef.name, name: fieldDef.name, defaultValue: fieldDef.value,
	onChange: fieldDef.onChange });
const mensagem = chave => chave;

/** Em "reais", os componentes que o teste precisa usar como são, e não a versão simplificada. Sem propriedades (null), devolve o componente sem desenhá-lo. */
export async function abrir(arquivo, propriedades = {}, reais = []) {
	const modulos = new Map();
	const stores = new Map();
	Object.assign(Modal, { perguntas: [], aceita: true });

	function trocado(nome) {
		if (/\/store\//.test(nome)) {
			stores.has(nome) || stores.set(nome, criarStore());
			return stores.get(nome);
		}
		const curto = path.basename(nome).replace(/\.jsx?$/, "");
		return { Messages: { get: mensagem, getEditable: mensagem }, Modal, FPDIRichText: EditorDeTexto, VerticalInput: Titulo,
			AttributeInput: Titulo, AttributeForm: { VerticalForm: () => null } }[curto] || (() => null);
	}
	function importar(nome) {
		if (/\.s?css$/.test(nome)) {
			return {};
		}
		const local = nome.replace(/^@\//, "forpdi/jsx/").match(/^forpdi\/(.*)/);
		if (!local) {
			return requerer(nome);
		}
		const base = path.join(raiz, local[1]);
		const caminho = ["", ".jsx", ".js", ".json"].map(fim => base + fim).find(existe => path.extname(existe) && existsSync(existe));
		if (/\.json$/.test(caminho)) {
			return JSON.parse(readFileSync(caminho, "utf8"));
		}
		return DE_VERDADE.test(caminho.replace(/\.jsx?$/, "")) || reais.includes(path.basename(caminho, ".jsx")) ? carregar(caminho)
			: { __esModule: true, default: trocado(caminho), safeUrl: url => url, sanitizeHtml: html => html, htmlToText };
	}
	function carregar(caminho) {
		if (!modulos.has(caminho)) {
			const modulo = { exports: {} };
			modulos.set(caminho, modulo);
			const { code } = babel.transformSync(readFileSync(caminho, "utf8"), { filename: caminho, cwd: raiz });
			new Function("require", "module", "exports", code)(importar, modulo, modulo.exports);
		}
		return modulos.get(caminho).exports;
	}

	const Tela = carregar(path.join(raiz, arquivo)).default;
	if (propriedades === null) {
		return Tela;
	}
	const avisos = [];
	const sucessos = [];
	const contexto = {
		roles: { ADMIN: true, MANAGER: true, COLABORATOR: true }, permissions: [], accessLevel: 100, policy: { id: 1, name: "Política" }, planMacro: { get: () => false, attributes: { id: 1, name: "PDI", archived: false } }, planRisk: { id: 1, name: "Plano", attributes: { id: 1, name: "Plano",
			policy: { id: 1, probability: "[Baixa][Alta]", impact: "[Baixo][Alto]", nline: 2, ncolumn: 2 } } },
		router: { push() {}, isActive: () => false, createHref: destino => "#" + destino }, tabPanel: { addTab() {}, removeTabByPath() {}, getTabByPath() {}, clearTabState() {}, state: { tabs: [] } },
		toastr: { addAlertError: texto => avisos.push(texto), addAlertSuccess: texto => sucessos.push(texto) }
	};
	const Contexto = React.createClass({
		childContextTypes: Object.fromEntries(Object.keys(contexto).map(nome => [nome, React.PropTypes.any])),
		getChildContext: () => contexto,
		render() { return this.props.children; }
	});
	let instancia;
	const elemento = document.getElementById("tela");
	ReactDOM.unmountComponentAtNode(elemento);
	const desenhar = mudancas => ReactDOM.render(React.createElement(Contexto, null,
		React.createElement(Tela, { ...propriedades, ...mudancas, ref: c => { instancia = c; } })), elemento);
	desenhar();

	/** O campo com este título: fechado, no painel; em edição, no formulário. */
	const campo = titulo => [...elemento.querySelectorAll(".panel-margins, .form-group.marginTop20")].find(no =>
		(no.querySelector(".budget-title") || { textContent: "" }).textContent.trim() === titulo
			|| [...no.querySelectorAll("input[type=text]")].some(i => i.defaultValue === titulo));
	const clicar = (titulo, seletor) => Simulate.click(campo(titulo).querySelector(seletor));
	return {
		instancia, avisos, sucessos, elemento,
		receber: desenhar, // outras propriedades, na mesma tela
		fechar: () => ReactDOM.unmountComponentAtNode(elemento),
		stores: () => [...stores.values()],
		modulo: arquivo => modulos.get(path.join(raiz, arquivo)).exports, // só os que o teste pediu como são
		limiteDoEnvio: () => Modal.limite,
		perguntas: Modal.perguntas,
		negar: () => { Modal.aceita = false; },
		clicarEm: seletor => Simulate.click(elemento.querySelector(seletor)),
		store: nome => [...stores].find(([caminho]) => caminho.endsWith("/" + nome + ".jsx"))[1],
		editar: titulo => clicar(titulo, ".mdi-pencil"),
		excluir: titulo => clicar(titulo, ".mdi-delete"),
		confirmar: titulo => clicar(titulo, ".mdi-check"),
		desistir: titulo => clicar(titulo, ".mdi-close"),
		salvar: () => Simulate.click(elemento.querySelector("button[type=submit]")),
		intitular(titulo) {
			const campoDoTitulo = elemento.querySelector("#field-description");
			campoDoTitulo.value = titulo;
			Simulate.change(campoDoTitulo);
		},
		enviar: () => Simulate.submit(elemento.querySelector("form")),
		textoDoLink: link => elemento.querySelector("a[href='" + link + "']").textContent.trim(),
		renomear: (titulo, novo) => { campo(titulo).querySelector("input[type=text]").value = novo; },
		digitar: (editor, texto) => Simulate.change(editor, { target: { value: texto } }),
		escrever: (titulo, texto) => Simulate.change(campo(titulo).querySelector("textarea"), { target: { value: texto } }),
		mudarTipo(titulo, tipo) {
			const lista = campo(titulo).querySelector("select");
			lista.value = [...lista.options].find(opcao => opcao.value === tipo).value;
			Simulate.change(lista);
		},
		anexar(titulo, id, nome) {
			Modal.enviado = { id, name: nome };
			Simulate.click(campo(titulo).querySelector(".fpdi-tabs-nav a"));
		}
	};
}
