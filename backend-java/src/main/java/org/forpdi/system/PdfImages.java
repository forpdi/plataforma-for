package org.forpdi.system;

import java.io.File;
import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.servlet.http.HttpServletRequest;

import org.forpdi.core.company.CompanyDomain;
import org.forpdi.core.event.Current;
import org.jboss.logging.Logger;

import com.controladora.base.Controladora;
import com.itextpdf.text.BadElementException;
import com.itextpdf.text.DocListener;
import com.itextpdf.text.Element;
import com.itextpdf.text.Image;
import com.itextpdf.text.html.simpleparser.ChainedProperties;
import com.itextpdf.text.html.simpleparser.HTMLWorker;
import com.itextpdf.text.html.simpleparser.ImageProvider;
import com.itextpdf.text.html.simpleparser.StyleSheet;

/**
 * Imagens dos documentos em PDF. O endereço da imagem vem do texto digitado pelo
 * usuário, então o servidor nunca o acessa: só valem imagens embutidas no texto e
 * arquivos que a própria instituição enviou.
 */
@RequestScoped
public class PdfImages implements ImageProvider {

	private static final Logger LOG = Logger.getLogger(PdfImages.class);
	private static final Pattern EMBEDDED = Pattern.compile("^data:image/[\\w.+-]+;base64,(.*)$",
			Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
	private static final Pattern ARCHIVE = Pattern.compile("^/plataforma-for/api/file/(\\d{1,18})$");
	private static final Pattern SOURCE = Pattern.compile("\\ssrc\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')",
			Pattern.CASE_INSENSITIVE);

	@Inject
	@Current
	private CompanyDomain domain;
	@Inject
	private ArchiveBS archives;
	@Inject
	private HttpServletRequest request;

	/**
	 * Lê uma imagem embutida ou enviada pela instituição.
	 *
	 * @return a imagem, ou null se o endereço não for aceito ou o conteúdo não for uma imagem
	 */
	public Image load(String source) {
		if (source == null || source.trim().isEmpty()) {
			return null;
		}
		try {
			byte[] content = this.read(source.trim());
			if (content != null) {
				return Image.getInstance(content);
			}
			LOG.warn("Imagem ignorada no PDF: o endereço não pertence à instituição.");
		} catch (IOException | BadElementException | RuntimeException ex) {
			LOG.warn("Imagem ignorada no PDF: não foi possível ler o conteúdo.", ex);
		}
		return null;
	}

	/** Lê a imagem de uma tag img, com as mesmas regras de {@link #load(String)}. */
	public Image loadTag(String tag) {
		Matcher matcher = SOURCE.matcher(tag);
		if (!matcher.find()) {
			return null;
		}
		return this.load(matcher.group(1) != null ? matcher.group(1) : matcher.group(2));
	}

	/** Converte HTML em elementos do PDF, sem buscar imagens fora da instituição. */
	public List<Element> parse(String html, StyleSheet styles) throws IOException {
		HashMap<String, Object> providers = new HashMap<>();
		providers.put(HTMLWorker.IMG_PROVIDER, this);
		return HTMLWorker.parseToList(new StringReader(html), styles, providers);
	}

	/** Nunca devolve null: nesse caso, o iText buscaria o endereço por conta própria. */
	@Override
	public Image getImage(String source, Map<String, String> attributes, ChainedProperties chain,
			DocListener document) {
		Image image = this.load(source);
		if (image != null) {
			return image;
		}
		try {
			return Image.getInstance(1, 1, 1, 8, new byte[] { (byte) 0xFF });
		} catch (BadElementException ex) {
			throw new IllegalStateException(ex);
		}
	}

	private byte[] read(String source) throws IOException {
		Matcher embedded = EMBEDDED.matcher(source);
		if (embedded.matches()) {
			return Base64.getMimeDecoder().decode(embedded.group(1));
		}
		File file = this.localFile(source);
		return file == null || !file.isFile() ? null : Files.readAllBytes(file.toPath());
	}

	private File localFile(String source) throws IOException {
		String path = source;
		String baseUrl = this.domain == null ? null : this.domain.getBaseUrl();
		if (baseUrl != null && !baseUrl.isEmpty() && path.startsWith(baseUrl)) {
			path = path.substring(baseUrl.replaceAll("/+$", "").length());
		}
		Matcher archive = ARCHIVE.matcher(path);
		if (archive.matches()) {
			Archive stored = this.archives.retrieve(Long.valueOf(archive.group(1)));
			return stored == null ? null : this.archives.fileOf(stored);
		}
		return new Controladora(this.request.getServletContext()).fileOf(path);
	}
}
