import assert from "node:assert/strict";
import { existsSync, globSync, readFileSync } from "node:fs";
import { test } from "node:test";

const arquivos = globSync("{jsx,jsx_forrisco}/**/*.{js,jsx}").filter((arquivo) => !arquivo.includes("vendor"));

/** Linhas que têm o padrão e não são aceitas. */
function linhas(padrao, aceita = () => false) {
	const achadas = [];
	for (const arquivo of arquivos) {
		readFileSync(arquivo, "utf8").split("\n").forEach((linha, indice) => {
			if (padrao.test(linha) && !aceita(linha)) {
				achadas.push(arquivo + ":" + (indice + 1) + " " + linha.trim());
			}
		});
	}
	return achadas;
}

test("há arquivos para conferir", () => assert.ok(arquivos.length > 100));

test("todo HTML dinâmico é tratado", () => {
	assert.deepEqual(linhas(/dangerouslySetInnerHTML=/, (linha) => /__html: (sanitizeHtml|markdownToHtml)\(/.test(linha)), []);
	assert.deepEqual(linhas(/\b(innerHTML|outerHTML)\b\s*\+?=|insertAdjacentHTML|document\.write/,
		(linha) => /innerHTML = "<\/?br\/?>"/.test(linha)), []);
	assert.deepEqual(linhas(/\.html\([^)]/), []);
	assert.deepEqual(linhas(/\.(parseHTML|createContextualFragment|append|prepend|after|before|replaceWith|wrap|wrapAll|wrapInner)\(/), []);
	// O jQuery monta na página o HTML que recebe: só elementos e seletores fixos.
	assert.deepEqual(linhas(/(?<![\w$])(\$|jQuery)\((?!document\)|\(\) =>|["'][#.[]|this\.(\$el|refs\[[^\]]+\]|getInputNode\(\))\))/), []);
});

test("não executa texto como código", () => {
	assert.deepEqual(linhas(/\beval\(|new Function\(/), []);
});

test("todo link montado pelo código é conferido ou começa por um caminho fixo", () => {
	const achados = [];
	for (const arquivo of arquivos) {
		for (const [, valor] of readFileSync(arquivo, "utf8").matchAll(/\bhref=\{\s*([^\n]*)/g)) {
			if (!/^(safeUrl\(|["'`](#|\/(?!\/)|mailto:))/.test(valor)) {
				achados.push(arquivo + " " + valor);
			}
		}
	}
	assert.deepEqual(achados, []);
});

test("não carrega conteúdo de outros servidores", () => {
	const pagina = readFileSync("index.html", "utf8");
	assert.doesNotMatch(pagina, /(src|href)=["'](https?:)?\/\//);
	assert.doesNotMatch(pagina, /<script(?![^>]*\ssrc=)/, "Scripts embutidos impedem a política de segurança de conteúdo");
	assert.deepEqual(linhas(/progolden\.com|forrisco\.org/), []);
	assert.deepEqual(linhas(/target="_blan(?!.*noopener)/), []);
});

// O botão, o carrossel e as dicas de contexto do Bootstrap 3 têm falhas que não serão corrigidas: ficam fora do projeto.
test("do Bootstrap, só há os componentes sem falhas conhecidas", () => {
	const usados = ["dropdown.js", "modal.js", "transition.js"];
	const carregados = globSync("{*.js,{jsx,jsx_forrisco}/**/*.{js,jsx}}").filter((arquivo) => !arquivo.startsWith("jsx/vendor/bootstrap/"))
		.flatMap((arquivo) => [...readFileSync(arquivo, "utf8").matchAll(/["'`]((?:[^"'`\s]*[/!])?bootstrap(?:-sass)?(?:\/[^"'`]*)?)["'`]/g)])
		.map(([, modulo]) => modulo);
	assert.deepEqual(carregados.sort(), usados.map((nome) => "forpdi/jsx/vendor/bootstrap/" + nome));
	assert.deepEqual(globSync("jsx/vendor/bootstrap/**/*.js").sort(), usados.map((nome) => "jsx/vendor/bootstrap/" + nome));
	assert.doesNotMatch(readFileSync("package.json", "utf8"), /"bootstrap(-sass)?"/);
	assert.doesNotMatch(readFileSync("yarn.lock", "utf8"), /^"?bootstrap(-sass)?@/m);
});

test("só imagens de perfil vão para a pasta pública", () => {
	const telas = linhas(/["'`]\/upload["'`]/).map((linha) => linha.split(":")[0]).sort();
	assert.deepEqual(telas, ["jsx/core/view/user/ProfileUser.jsx", "jsx/core/view/user/UserEdit.jsx"]);
});

test("todo campo com máscara é lido sem os sublinhados", () => {
	assert.deepEqual(linhas(/getRawValue\(/).map((linha) => linha.split(":")[0]), ["jsx/core/util/string.js"]);
	assert.equal(linhas(/maskedText\(el\.mask\)/).length, 4);
});

test("a recuperação de senha mostra a mensagem do servidor sem emendas", () => {
	const tela = readFileSync("jsx/core/view/user/RecoverPassword.jsx", "utf8");
	assert.match(tela, /\n\s*model\.message \+ " " \+ Messages\.get\("label\.recoveryPasswordRecoverySpam"\),/);
});

test("a tela de usuários reconhece a própria pessoa pelo id, e não pelo CPF, que pode ser omitido", () => {
	assert.deepEqual(linhas(/\bcpf\b.*(==|!=).*UserSession/), []);
	assert.match(readFileSync("jsx/core/view/user/Users.jsx", "utf8"), /sameUser = UserSession\.attributes\.user != null && UserSession\.attributes\.user\.id == model\.id;/);
});

/** Confere no texto o que só daria para testar com um navegador. */
test("o convite só vai por e-mail, porque o servidor não mostra o código dele", () => {
	assert.deepEqual(linhas(/inviteToken/), []);
});

test("falhas de envio e de gravação são avisadas", () => {
	const janela = readFileSync("jsx/core/widget/Modal.jsx", "utf8");
	assert.equal(janela.match(/onFailure\.call\(/g).length, 2);
	assert.equal(janela.match(/onFailure\.call\(me, opts\.jqXHR\.responseJSON \|\| \{message: "[^"]+"\}\)/g).length, 2);
	assert.match(readFileSync("jsx/vendor/FPDIRichText.jsx", "utf8"), /onFailure = resp => \{\s*Modal\.hide\(\);\s*this\.context\.toastr\.addAlertError\(resp\.message\);/);
});

test("os anexos usam o nome devolvido pelo servidor, que pode ter perdido caracteres", () => {
	assert.deepEqual(linhas(/Modal\.fileName/), []);
});

test("a tela só anuncia tipos de anexo que o servidor aceita", () => {
	const tela = readFileSync("jsx/planning/view/field/AttachmentField.jsx", "utf8");
	assert.doesNotMatch(tela, /\bxml\b/i);
});

test("a edição de conta de outra instituição só mostra o e-mail e o nível de acesso", () => {
	const tela = readFileSync("jsx/core/view/user/UserEdit.jsx", "utf8");
	assert.match(tela, /model && model\.restricted \? fields\.filter\(\(\{ name \}\) => name == "email" \|\| name == "accessLevel"\) : fields/);
	assert.match(tela, /if \(!this\.state\.model\.restricted\) \{/);
});

test("editar um item ou subitem reenvia o link do anexo, que o servidor apagaria", () => {
	for (const tela of ["ItemRegister", "SubItemRegister"]) {
		const texto = readFileSync("jsx_forrisco/planning/view/policy/item/" + tela + ".jsx", "utf8");
		const carregados = texto.match(/fields\.push\(\{[^}]*\}\)/g).filter(campo => /isText:/.test(campo));
		assert.equal(carregados.length, 2, tela);
		for (const campo of carregados) {
			assert.match(campo, /fileLink: .*\.fileLink/, tela);
		}
		assert.match(texto, /setItem\(index,\s*item\)\s*\{[^}]*\.fileLink\s*=\s*item\.fileLink/, tela);
	}
	for (const tela of ["EditPlanRiskItem", "subitem/EditPlanRiskSubItem"]) {
		assert.match(readFileSync("jsx_forrisco/planning/view/plan/item/" + tela + ".jsx", "utf8"),
			/submitFields\.push\(\{[^}]*fileLink: field\.fileLink/, tela);
	}
});

test("as telas de item da política deixam de ouvir a store ao serem fechadas", () => {
	for (const tela of ["ItemRegister", "SubItemRegister"]) {
		const texto = readFileSync("jsx_forrisco/planning/view/policy/item/" + tela + ".jsx", "utf8");
		assert.equal(texto.match(/Store\.on\(/g).length, texto.match(/^\t+\}, (me|this)\);$/gm).length, tela);
	}
});

// A construção da imagem só tem a pasta frontend-web. O comando do CLAUDE.md traz também os arquivos do backend.
const TEXTOS = "../backend-java/src/main/resources/properties/messages.properties";

test("todo texto usado na interface existe no backend", { skip: !existsSync(TEXTOS) && "sem o backend" }, () => {
	const existentes = new Set([...readFileSync(TEXTOS, "utf8").matchAll(/^\s*([\w.-]+)\s*[=:]/gm)].map(([, chave]) => chave));
	const usados = arquivos.flatMap((arquivo) =>
		[...readFileSync(arquivo, "utf8").matchAll(/Messages\.get(?:Editable)?\(\s*["'`]([^"'`$]+)["'`]\s*[,)]/g)].map(([, chave]) => chave));
	assert.ok(usados.length > 1000, usados.length + " textos");
	assert.deepEqual([...new Set(usados)].filter((chave) => !existentes.has(chave)), []);
	assert.deepEqual(linhas(/\b\w+=\{?["']label\./), [], "O nome do texto apareceria na tela");
});

/** Sem isso, salvar trocaria em silêncio um valor que saiu da lista, como o responsável que deixou a instituição. */
test("toda lista com pessoas, cidades ou temas mantém o valor gravado", () => {
	const semProtecao = arquivos.flatMap((arquivo) => {
		const texto = readFileSync(arquivo, "utf8");
		return [...texto.matchAll(/type: ?["']select["']/g)].filter(({ index }) => {
			let fim = index;
			for (let abertas = 0; abertas >= 0; fim++) {
				abertas += texto[fim] === "{" ? 1 : texto[fim] === "}" ? -1 : 0;
			}
			return !texto.slice(index, fim).includes("keepValue: true");
		}).map(() => arquivo.split("/").pop());
	});
	assert.deepEqual(semProtecao.sort(), [
		"EditPlanRisk.jsx", // acrescenta a política do plano à lista
		"FeedbackPost.jsx", "Incident.jsx", "Incident.jsx", "ReportProblem.jsx", // opções fixas
		"Monitor.jsx", "Monitor.jsx", "Monitor.jsx", "Monitor.jsx", // probabilidade e impacto: o gravado é reenviado
		"PolicyEdit.jsx", "PolicyEdit.jsx", "PolicyEdit.jsx", "PolicyEdit.jsx", // a matriz pede para escolher de novo
		"RegistryPlanRisk.jsx", "UserInvite.jsx", // cadastros novos
		"RiskRegister.jsx" // pede para escolher de novo
	].sort());
});

/** Sem a versão, o Google entregaria sempre a mais nova, sem que ninguém a conferisse antes. */
test("os gráficos do Google usam uma versão fixa", () => {
	const usos = arquivos.map((arquivo) => readFileSync(arquivo, "utf8")).join("\n").match(/<Chart\b[^>]*>/g);
	assert.equal(usos.length, 2);
	assert.deepEqual(usos.filter((uso) => !/chartVersion="52"/.test(uso)), []);
});
