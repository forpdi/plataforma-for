package org.forpdi.system;

import org.forpdi.core.abstractions.BusinessRuleException;
import java.io.File;
import java.io.IOException;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.servlet.ServletContext;

import org.forpdi.core.company.CompanyDomain;
import org.forpdi.core.event.Current;
import org.forpdi.core.properties.SystemConfigs;

import com.controladora.base.Controladora;

import br.com.caelum.vraptor.boilerplate.HibernateBusiness;
import br.com.caelum.vraptor.observer.upload.UploadedFile;

/**
 * Anexos privados. Ficam fora da pasta publicada pelo servidor web e só são
 * entregues à instituição que os enviou.
 */
@RequestScoped
public class ArchiveBS extends HibernateBusiness {

	public static final long MAX_FILE_SIZE = 5L * 1024 * 1024;
	private static final int MAX_NAME_LENGTH = 255;

	@Inject
	@Current
	private CompanyDomain domain;

	public Archive store(UploadedFile upload) throws IOException {
		if (this.domain == null) {
			throw new BusinessRuleException("Não há instituição definida para este endereço.");
		}
		String storedName = this.privateStorage().store(upload.getFileName(), upload.getFile(), MAX_FILE_SIZE);
		String name = upload.getFileName();
		Archive archive = new Archive();
		archive.setName(name.length() > MAX_NAME_LENGTH ? name.substring(name.length() - MAX_NAME_LENGTH) : name);
		archive.setStoredName(storedName);
		archive.setCompany(this.domain.getCompany());
		this.persist(archive);
		return archive;
	}

	/**
	 * Recupera um anexo da instituição atual. A posse nunca é deduzida aqui: os links dos
	 * campos são texto livre, e qualquer instituição poderia citar o anexo de outra.
	 *
	 * @return o anexo, ou null se não existir ou pertencer a outra instituição
	 */
	public Archive retrieve(Long id) {
		Archive archive = this.exists(id, Archive.class);
		if (archive == null || archive.isDeleted() || archive.getCompany() == null || this.domain == null) {
			return null;
		}
		return archive.getCompany().getId().equals(this.domain.getCompany().getId()) ? archive : null;
	}

	/** Localiza o conteúdo no disco. Os anexos antigos ficam na pasta de uploads, com o nome original. */
	public File fileOf(Archive archive) throws IOException {
		if (archive.getStoredName() != null) {
			return this.privateStorage().resolve(archive.getStoredName());
		}
		ServletContext context = this.request.getServletContext();
		return new FileStorage(context.getInitParameter(Controladora.URL_UPLOAD_FILE)).resolve(archive.getName());
	}

	private FileStorage privateStorage() {
		return new FileStorage(SystemConfigs.getConfig("store.files", null));
	}
}
