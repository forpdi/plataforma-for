import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";
import { abrir } from "../jsx_forrisco/core/util/tela.mjs";

globalThis.EnvInfo = { company: null };
globalThis.jQuery = { ajax() {} };
globalThis.BACKEND_URL = "/";

/** Acima do limite, o Apache recusa o arquivo sem dizer o motivo. */
test("a importação de planos avisa o limite do servidor", async () => {
	const tela = await abrir("jsx/MainMenu.jsx", { location: { pathname: "/" } });
	tela.instancia.importPlans();
	const servidor = Number(readFileSync(new URL("../conf/plataforma-for.conf", import.meta.url), "utf8").match(/Content-Length\} -le (\d+)"/)[1]);
	const limite = tela.limiteDoEnvio() * 10e5; // a conta de Modal.uploadFile
	assert.ok(limite < servidor && limite > servidor * 0.9, limite + " e " + servidor);
});
