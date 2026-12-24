package org.forpdi.core.company;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.Serializable;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.SessionScoped;

/** Arquivo de backup enviado pelo usuário, que aguarda a chamada de restauração na mesma sessão. */
@SessionScoped
public class RestoreUpload implements Serializable {
	private static final long serialVersionUID = 1L;

	private File file;
	private Long companyId;

	/** Guarda o arquivo para a instituição informada, substituindo o anterior. */
	public synchronized void store(InputStream content, Long companyId) throws IOException {
		this.discard();
		File target = File.createTempFile("restauracao-", ".fbk");
		try {
			Files.copy(content, target.toPath(), StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException ex) {
			Files.deleteIfExists(target.toPath());
			throw ex;
		}
		this.file = target;
		this.companyId = companyId;
	}

	/** Entrega o arquivo uma única vez. Quem recebe fica responsável por excluí-lo. */
	public synchronized File take(Long companyId) {
		if (this.file == null || !this.companyId.equals(companyId)) {
			return null;
		}
		File taken = this.file;
		this.file = null;
		return taken;
	}

	@PreDestroy
	public synchronized void discard() {
		if (this.file != null) {
			this.file.delete();
			this.file = null;
		}
	}
}
