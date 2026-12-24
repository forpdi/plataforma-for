package org.forpdi.testes;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/** Resposta HTTP produzida por um controller executado pelo {@link Cenario}. */
public class Resposta {

	private final int status;
	private final String corpo;

	Resposta(int status, String corpo) {
		this.status = status;
		this.corpo = corpo;
	}

	public int status() {
		return this.status;
	}

	public String corpo() {
		return this.corpo;
	}

	public JsonObject json() {
		return new JsonParser().parse(this.corpo).getAsJsonObject();
	}

	public JsonElement dados() {
		return this.json().get("data");
	}

	public boolean sucesso() {
		return this.status == 200 && this.json().get("success").getAsBoolean();
	}

	/** Verdadeiro quando o acesso foi negado ou o registro foi tratado como inexistente. */
	public boolean negada() {
		return this.status == 401 || this.status == 403 || this.status == 404;
	}

	@Override
	public String toString() {
		return this.status + " " + this.corpo;
	}
}
