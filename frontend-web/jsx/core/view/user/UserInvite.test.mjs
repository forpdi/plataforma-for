import assert from "node:assert/strict";
import { createRequire } from "node:module";
import { test } from "node:test";
import { abrir } from "../../../../jsx_forrisco/core/util/tela.mjs";

Object.assign(globalThis, { $: createRequire(import.meta.url)("jquery"), EnvInfo: { company: { id: 1 } } });

test("depois de uma recusa, o convite pode ser enviado de novo", async () => {
	const tela = await abrir("jsx/core/view/user/UserInvite.jsx", {}, ["Form", "VerticalInput", "AccessLevels"]);
	const campo = nome => tela.elemento.querySelector("[name=" + nome + "]");
	campo("name").value = "Léo";
	campo("email").value = "leo@a.edu.br";
	campo("accessLevel").selectedIndex = 1;
	const botao = tela.elemento.querySelector("[type=submit]");
	for (const evento of ["fail", "unauthorized"]) {
		tela.enviar();
		assert.equal(tela.store("User").enviados.at(-1).data.email, "leo@a.edu.br");
		assert.ok(botao.disabled, "um segundo clique enviaria outro convite");
		tela.store("User").responder(evento, "E-mail já cadastrado");
		assert.ok(!botao.disabled, evento);
	}
});
