package org.forpdi.system.factory;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.Test;

import com.google.gson.JsonPrimitive;

public class GsonBrazilianDateConverterTest {

	private final GsonBrazilianDateConverter conversor = new GsonBrazilianDateConverter();

	private Date ler(String texto) {
		return conversor.deserialize(new JsonPrimitive(texto), Date.class, null);
	}

	@Test
	public void leDataComESemHorario() throws Exception {
		SimpleDateFormat formato = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
		assertEquals(formato.parse("2026-03-09 14:05:06"), ler("09/03/2026 14:05:06"));
		assertEquals(formato.parse("2026-03-09 00:00:00"), ler("09/03/2026"));
		assertNull(ler("texto"));
		assertEquals("09/03/2026 14:05:06",
				conversor.serialize(formato.parse("2026-03-09 14:05:06"), Date.class, null).getAsString());
	}

	@Test
	public void requisicoesSimultaneasNaoMisturamDatas() throws Exception {
		ExecutorService threads = Executors.newFixedThreadPool(8);
		try {
			List<Future<Boolean>> resultados = new ArrayList<>();
			for (int t = 0; t < 8; t++) {
				String texto = String.format("%02d/%02d/20%02d 10:%02d:00", t + 1, t + 1, t + 10, t);
				resultados.add(threads.submit(() -> {
					for (int i = 0; i < 5000; i++) {
						Date data = ler(texto);
						if (data == null || !texto.equals(conversor.serialize(data, Date.class, null).getAsString())) {
							return false;
						}
					}
					return true;
				}));
			}
			for (Future<Boolean> resultado : resultados) {
				assertEquals(true, resultado.get());
			}
		} finally {
			threads.shutdownNow();
		}
	}
}
