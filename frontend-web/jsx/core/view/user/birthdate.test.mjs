import assert from "node:assert/strict";
import { test } from "node:test";
import { abrir } from "../../../../jsx_forrisco/core/util/tela.mjs";

Object.assign(globalThis, { EnvInfo: { company: { id: 1 } }, $: () => ({ daterangepicker() {} }) });
const PESSOA = { id: 5, name: "Ana", email: "ana@example.org", cpf: "", birthdate: "01/02/1990", accessLevel: 15 };

test("uma data de nascimento escolhida e cancelada volta à gravada", async () => {
	for (const [arquivo, evento, resposta, editar, formulario] of [["UserEdit", "retrieve", { attributes: PESSOA }, "isEditUser", "editUser"],
		["ProfileUser", "retrieve-user-profile", { data: PESSOA }, "editUser", "profileEditUser"]]) {
		const tela = await abrir("jsx/core/view/user/" + arquivo + ".jsx", { params: { modelId: 5 }, location: { pathname: "/users/5" } }, ["Form", "VerticalInput"]);
		tela.store("UserSession").get = () => PESSOA;
		tela.store("User").responder(evento, resposta);
		tela.instancia.setState({ [editar]: true });
		const valor = () => tela.instancia.refs[formulario].refs.birthdate.props.fieldDef.value;
		assert.equal(valor(), "01/02/1990", arquivo);
		tela.instancia.onStartDateChange({ format: () => "05/02/1990" });
		assert.equal(valor(), "05/02/1990");
		tela.instancia.refreshAccept();
		tela.instancia.setState({ [editar]: true });
		assert.equal(valor(), "01/02/1990", arquivo);
	}
});
