import assert from "node:assert/strict";
import { test } from "node:test";
import string, { maskedText, numberToEdit } from "./string.js";

test("reconhece textos vazios", () => {
	for (const vazio of [null, undefined, "", "  \t"]) {
		assert.equal(string(vazio).isEmpty(), true);
	}
	assert.equal(string(0).isEmpty(), false);
	assert.equal(string("a").isEmpty(), false);
});

test("encurta nomes longos", () => {
	assert.equal(string("  Plano de Desenvolvimento ").trim().substr(0, 5).concat("...").toString(), "Plano...");
	assert.equal(string("Plano de Desenvolvimento").truncate(12).s, "Plano de...");
	assert.equal(string("Desenvolvimento").truncate(5, "...").toString(), "Desen...");
	assert.equal(string("curto").truncate(80).toString(), "curto");
});

test("compara e converte como texto comum", () => {
	assert.equal(string("123") == "123", true);
	assert.equal(+string("09/10/2026").substring(6, 11), 2026);
	assert.equal("" + string("a"), "a");
});

test("campo com máscara em branco ou incompleto não envia sublinhados", () => {
	const mascara = (texto) => ({ getRawValue: () => texto });
	assert.equal(maskedText(mascara("___________")), "");
	assert.equal(maskedText(mascara("3533334444_")), "3533334444");
	assert.equal(maskedText(mascara("35999999999")), "35999999999");
});

test("moeda e porcentagem voltam para a edição sem o símbolo", () => {
	assert.equal(numberToEdit("R$ 1.234,56"), "1234,56");
	assert.equal(numberToEdit("5,5%"), "5,5");
	assert.equal(numberToEdit("12"), "12");
	assert.equal(numberToEdit(null), "");
	assert.equal(numberToEdit(undefined), "");
});
