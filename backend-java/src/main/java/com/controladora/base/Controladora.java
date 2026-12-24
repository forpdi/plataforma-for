package com.controladora.base;

import org.forpdi.core.abstractions.BusinessRuleException;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;

import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.fileupload.FileItem;
import org.apache.commons.fileupload.FileUploadException;
import org.apache.commons.fileupload.disk.DiskFileItemFactory;
import org.apache.commons.fileupload.servlet.ServletFileUpload;
import org.forpdi.system.FileStorage;

/**
 * Recebe os arquivos publicados na pasta de uploads, como fotos de perfil e anexos.
 */
public class Controladora {

	public static final String URL_UPLOAD_FILE = "ARQUIVO_UPLOAD_FORPDI";
	public static final String URL_DOWNLOAD_FILE = "ARQUIVO_DOWNLOAD_FORPDI";
	private static final long MAX_FILE_SIZE = 2L * 1024 * 1024;
	/** Folga para os campos do formulário e os cabeçalhos do multipart. */
	private static final long MAX_REQUEST_SIZE = MAX_FILE_SIZE + 64L * 1024;

	private final FileStorage storage;
	private final String downloadPath;

	public Controladora(ServletContext context) {
		this.storage = new FileStorage(context.getInitParameter(URL_UPLOAD_FILE));
		this.downloadPath = context.getInitParameter(URL_DOWNLOAD_FILE);
	}

	/** Indica se a URL aponta para um arquivo recebido por esta classe. */
	public boolean isUploadedFile(String url) {
		return url != null && url.startsWith(this.downloadPath + "/")
				&& url.substring(this.downloadPath.length() + 1).matches("[A-Za-z0-9][A-Za-z0-9._-]*");
	}

	/** Localiza no disco o arquivo de uma URL recebida por esta classe, ou null se a URL for outra. */
	public File fileOf(String url) throws IOException {
		return this.isUploadedFile(url) ? this.storage.resolve(url.substring(this.downloadPath.length() + 1)) : null;
	}

	/**
	 * Remove um arquivo da pasta de uploads.
	 *
	 * @return true se o arquivo existia e foi removido
	 */
	public boolean removeArquivo(String nomeArquivo) throws IOException {
		return this.storage.delete(nomeArquivo);
	}

	/**
	 * Grava o arquivo da requisição multipart com um nome gerado pelo servidor.
	 *
	 * @return URL do arquivo armazenado
	 * @throws IllegalArgumentException se não houver arquivo ou se ele não for aceito
	 */
	public String enviaArquivo(HttpServletRequest request) throws IOException, FileUploadException {
		if (!ServletFileUpload.isMultipartContent(request)) {
			throw new BusinessRuleException("Nenhum arquivo foi enviado.");
		}
		ServletFileUpload upload = new ServletFileUpload(new DiskFileItemFactory());
		upload.setFileSizeMax(MAX_FILE_SIZE);
		upload.setSizeMax(MAX_REQUEST_SIZE);
		for (FileItem item : upload.parseRequest(request)) {
			try {
				if (!item.isFormField()) {
					try (InputStream content = item.getInputStream()) {
						return this.downloadPath + "/"
								+ this.storage.store(item.getName(), content, MAX_FILE_SIZE);
					}
				}
			} finally {
				item.delete();
			}
		}
		throw new BusinessRuleException("Nenhum arquivo foi enviado.");
	}
}
