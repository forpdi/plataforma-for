package org.forpdi.system;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.URI;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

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
			} catch (Exception ex) {
				LOG.warnf("Imagem de outro site ignorada no PDF: %s", ex.toString());
			}
			this.found.put(key, content);
		}
		return this.found.get(key);
	}

	private byte[] open(URI address, boolean isLogo, int redirects) throws IOException {
		if (!this.accepts(address, isLogo)) {
			throw new IOException("endereço não aceito");
		}
		HttpURLConnection connection = (HttpURLConnection) address.toURL().openConnection();
		connection.setInstanceFollowRedirects(false); // cada endereço precisa ser conferido
		connection.setConnectTimeout(this.remaining());
		connection.setReadTimeout(this.remaining());
		Thread limit = this.closeAtDeadline(connection);
		try {
			int status = connection.getResponseCode();
			if (status >= 300 && status < 400 && connection.getHeaderField("Location") != null) {
				if (redirects == 0) {
					throw new IOException("redirecionamentos demais");
				}
				return this.open(address.resolve(connection.getHeaderField("Location")), isLogo, redirects - 1);
			}
			if (status != HttpURLConnection.HTTP_OK) {
				throw new IOException("resposta " + status);
			}
			try (InputStream input = connection.getInputStream()) {
				return this.read(connection, input);
			}
		} finally {
			limit.interrupt();
			connection.disconnect();
		}
	}

	private byte[] read(HttpURLConnection connection, InputStream input) throws IOException {
		java.io.ByteArrayOutputStream content = new java.io.ByteArrayOutputStream();
		byte[] block = new byte[8192];
		for (int size = input.read(block); size >= 0; size = input.read(block)) {
			content.write(block, 0, size);
			this.total += size;
			if (content.size() > MAX_BYTES || this.total > MAX_TOTAL) {
				throw new IOException("imagens grandes demais");
			}
			connection.setReadTimeout(this.remaining());
		}
		return content.toByteArray();
	}

	/** Quem responde aos poucos renovaria o limite de cada leitura e prenderia a exportação. */
	private Thread closeAtDeadline(HttpURLConnection connection) {
		long nanos = this.deadline - System.nanoTime();
		Thread limit = new Thread(() -> {
			try {
				Thread.sleep(Duration.ofNanos(nanos).toMillis());
				connection.disconnect();
			} catch (InterruptedException ex) {
				Thread.currentThread().interrupt(); // a resposta terminou antes
			}
		}, "pdf-image-limit");
		limit.setDaemon(true);
		limit.start();
		return limit;
	}

	private int remaining() throws IOException {
		long millis = (this.deadline - System.nanoTime()) / 1_000_000;
		if (millis <= 0) {
			throw new IOException("tempo esgotado");
		}
		return (int) Math.min(millis, 5000);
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
