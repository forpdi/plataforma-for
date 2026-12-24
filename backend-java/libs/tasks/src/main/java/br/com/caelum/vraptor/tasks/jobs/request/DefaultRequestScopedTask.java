package br.com.caelum.vraptor.tasks.jobs.request;

import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.stream.Collectors;

/** Mesma tarefa da biblioteca original, com o cliente HTTP do Java no lugar do commons-httpclient. */
public class DefaultRequestScopedTask implements RequestScopedTask {

	private URL endpoint;
	private Map<String, Object> params;

	@Override
	public void execute() {
		String body = this.params.entrySet().stream().filter(param -> !param.getKey().startsWith("task-"))
				.map(param -> encode(param.getKey()) + "=" + encode(param.getValue().toString()))
				.collect(Collectors.joining("&"));
		HttpRequest request = HttpRequest.newBuilder(URI.create(this.endpoint.toExternalForm()))
				.timeout(Duration.ofMinutes(5)).header("Content-Type", "application/x-www-form-urlencoded")
				.POST(BodyPublishers.ofString(body)).build();
		int status;
		try {
			status = HttpClient.newHttpClient().send(request, BodyHandlers.discarding()).statusCode();
		} catch (IOException ex) {
			throw new RuntimeException(ex);
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new RuntimeException(ex);
		}
		if (status < 200 || status > 299) {
			throw new RuntimeException("Task failed with status code " + status);
		}
	}

	private static String encode(String value) {
		return URLEncoder.encode(value, StandardCharsets.UTF_8);
	}

	@Override
	public void setup(URL endpoint, Map<String, Object> params) {
		this.endpoint = endpoint;
		this.params = params;
	}
}
