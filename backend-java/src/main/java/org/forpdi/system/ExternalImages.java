package org.forpdi.system;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import jakarta.enterprise.context.RequestScoped;

import org.jboss.logging.Logger;

/**
 * Busca as imagens dos PDFs que ficam em outros sites, sem deixar que o texto de alguém use o servidor para chegar à rede
 * interna. O endereço do logotipo é definido só pelo administrador do sistema e pode ser da própria rede.
 */
@RequestScoped
public class ExternalImages {

	private static final Logger LOG = Logger.getLogger(ExternalImages.class);
	private static final int MAX_BYTES = 5 * 1024 * 1024;
	private static final int MAX_TOTAL = 4 * MAX_BYTES;
	private static final int MAX_IMAGES = 30;
	private static final int MAX_REDIRECTS = 3;
	/** Que parte do prazo cada site tem para começar a responder, para que um parado não gaste o dos outros. */
	private static final int ANSWER_SHARE = 5;
	private static final HttpClient CLIENT = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER)
			.version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(5)).build();
	private final Duration maxTime;

	private final Map<String, byte[]> found = new HashMap<>();
	private long deadline;
	private int total;

	public ExternalImages() {
		this(Duration.ofSeconds(30));
	}

	ExternalImages(Duration maxTime) {
		this.maxTime = maxTime;
	}

	/** @return o conteúdo, ou null se o endereço não for aceito ou não responder a tempo */
	public byte[] fetch(String address, boolean isLogo) {
		if (!address.regionMatches(true, 0, "http", 0, 4)) {
			return null;
		}
		if (this.deadline == 0) {
			this.deadline = System.nanoTime() + this.maxTime.toNanos();
		}
		String key = isLogo + address;
		if (!this.found.containsKey(key) && this.found.size() < MAX_IMAGES) {
			byte[] content = null;
			try {
				content = this.open(new URI(address), isLogo, MAX_REDIRECTS);
			} catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
			} catch (Exception ex) {
				LOG.warnf("Imagem de outro site ignorada no PDF: %s", ex.toString());
			}
			this.found.put(key, content);
		}
		return this.found.get(key);
	}

	private byte[] open(URI address, boolean isLogo, int redirects) throws IOException, InterruptedException {
		if (!this.accepts(address, isLogo)) {
			throw new IOException("endereço não aceito");
		}
		HttpResponse<byte[]> response = this.send(HttpRequest.newBuilder(address).build());
		Optional<String> location = response.headers().firstValue("Location");
		if (response.statusCode() >= 300 && response.statusCode() < 400 && location.isPresent()) {
			if (redirects == 0) {
				throw new IOException("redirecionamentos demais");
			}
			return this.open(address.resolve(location.get()), isLogo, redirects - 1); // cada endereço é conferido
		}
		if (response.statusCode() != 200) {
			throw new IOException("resposta " + response.statusCode());
		}
		this.total += response.body().length;
		return response.body();
	}

	/** Só o cancelamento encerra a leitura de quem responde aos poucos: os limites de cada leitura seriam renovados. */
	private HttpResponse<byte[]> send(HttpRequest request) throws IOException, InterruptedException {
		int limit = Math.min(MAX_BYTES, MAX_TOTAL - this.total);
		CompletableFuture<Void> answered = new CompletableFuture<>();
		CompletableFuture<HttpResponse<byte[]>> response = CLIENT.sendAsync(request, info -> {
			answered.complete(null);
			return new LimitedBody(limit);
		});
		try {
			CompletableFuture.anyOf(answered, response).get(Math.min(this.remaining(), this.maxTime.toNanos() / ANSWER_SHARE), TimeUnit.NANOSECONDS);
			return response.get(this.remaining() / 2, TimeUnit.NANOSECONDS); // sobra tempo para as seguintes
		} catch (TimeoutException ex) {
			throw new IOException("tempo esgotado", ex);
		} catch (ExecutionException ex) {
			throw new IOException(ex.getCause());
		} finally {
			response.cancel(true);
		}
	}

	private long remaining() {
		return this.deadline - System.nanoTime();
	}

	/** Guarda a resposta até o limite de tamanho. */
	private static class LimitedBody implements HttpResponse.BodySubscriber<byte[]> {

		private final CompletableFuture<byte[]> result = new CompletableFuture<>();
		private final ByteArrayOutputStream content = new ByteArrayOutputStream();
		private final int limit;
		private Flow.Subscription subscription;

		LimitedBody(int limit) {
			this.limit = limit;
		}

		@Override
		public CompletionStage<byte[]> getBody() {
			return this.result;
		}

		@Override
		public void onSubscribe(Flow.Subscription newSubscription) {
			this.subscription = newSubscription;
			newSubscription.request(Long.MAX_VALUE);
		}

		@Override
		public void onNext(List<ByteBuffer> buffers) {
			for (ByteBuffer buffer : buffers) {
				if (this.content.size() + buffer.remaining() > this.limit) {
					this.subscription.cancel();
					this.result.completeExceptionally(new IOException("imagens grandes demais"));
					return;
				}
				byte[] block = new byte[buffer.remaining()];
				buffer.get(block);
				this.content.write(block, 0, block.length);
			}
		}

		@Override
		public void onError(Throwable error) {
			this.result.completeExceptionally(error);
		}

		@Override
		public void onComplete() {
			this.result.complete(this.content.toByteArray());
		}
	}

	/** A JVM guarda por 30 segundos o resultado desta busca de nome, e a conexão usa o mesmo. */
	boolean accepts(URI address, boolean isLogo) throws IOException {
		boolean secure = "https".equalsIgnoreCase(address.getScheme());
		int port = address.getPort() < 0 ? secure ? 443 : 80 : address.getPort();
		if (!secure && !"http".equalsIgnoreCase(address.getScheme()) || address.getHost() == null || address.getRawUserInfo() != null
				|| !isLogo && port != 80 && port != 443) {
			return false;
		}
		for (InetAddress ip : InetAddress.getAllByName(address.getHost())) {
			if (!(isPublic(ip) || isLogo && isInternal(ip))) {
				return false;
			}
		}
		return true;
	}

	/** Endereços 10.x, 172.16-31.x, 192.168.x e fc00::/7. Os da própria máquina e os de metadados da nuvem não entram. */
	static boolean isInternal(InetAddress ip) {
		return ip.isSiteLocalAddress() || !(ip instanceof Inet4Address) && (ip.getAddress()[0] & 0xFE) == 0xFC;
	}

	static boolean isPublic(InetAddress ip) {
		if (ip.isAnyLocalAddress() || ip.isLoopbackAddress() || ip.isLinkLocalAddress() || ip.isMulticastAddress() || isInternal(ip)) {
			return false;
		}
		int first = ip.getAddress()[0] & 0xFF;
		int second = ip.getAddress()[1] & 0xFF;
		int third = ip.getAddress()[2] & 0xFF;
		if (ip instanceof Inet4Address) {
			return first != 0 && first < 240 && !(first == 100 && second >= 64 && second < 128) && !(first == 192 && second == 0 && (third == 0 || third == 2))
					&& !(first == 198 && (second == 18 || second == 19));
		}
		// Só 2000::/3, menos o 6to4 (2002::/16) e o Teredo (2001::/32), que levam um IPv4 dentro.
		boolean tunnel = first == 0x20 && (second == 0x02 || second == 0x01 && ip.getAddress()[2] == 0 && ip.getAddress()[3] == 0);
		return first >> 5 == 1 && !tunnel;
	}
}
