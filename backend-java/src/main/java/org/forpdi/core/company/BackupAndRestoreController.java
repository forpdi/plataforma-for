package org.forpdi.core.company;


import java.io.File;
import java.net.URLEncoder;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.util.List;

import javax.inject.Inject;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.validation.constraints.NotNull;

import org.forpdi.core.event.Current;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.core.user.authz.Permissioned;
import org.forpdi.core.user.authz.permission.ExportDataPermission;
import org.forpdi.core.user.authz.permission.RestoreDataPermission;
import org.forpdi.core.utils.Util;
import org.forpdi.system.Archive;
import org.forpdi.system.ArchiveBS;


import br.com.caelum.vraptor.Controller;
import br.com.caelum.vraptor.Get;
import br.com.caelum.vraptor.Post;
import br.com.caelum.vraptor.boilerplate.AbstractController;
import br.com.caelum.vraptor.boilerplate.NoCache;
import br.com.caelum.vraptor.observer.upload.UploadSizeLimit;
import br.com.caelum.vraptor.observer.upload.UploadedFile;

@Controller
public class BackupAndRestoreController extends AbstractController  {

	@Inject private BackupAndRestoreHelper dbbackup;
	@Inject private ArchiveBS archiveBS;
	@Inject @Current private CompanyDomain domain;
	@Inject
	private HttpServletRequest request;
	
	private static UploadedFile file = null;
	
	/**
	 * Backup das tabelas
	 * 
	 *@param id 
	 *		id plano macro
	 *
	 */
	@Get("api/company/export")
	@Permissioned(value=AccessLevels.COMPANY_ADMIN, permissions= {ExportDataPermission.class})
	public void validexport() {
		try {
			
			if (this.domain == null || this.domain.getCompany() == null) {
				this.fail("Não há instituição cadastrada para exportar");
				return;
			}
			this.success();
		} catch (Throwable ex) {
			LOGGER.error("Unexpected runtime error", ex);
			this.response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
			this.result.nothing();
		}
	}
	
	@Get("api/company/export-plans")
	@Permissioned(value = AccessLevels.COMPANY_ADMIN, permissions = { ExportDataPermission.class })
	public void export(String ids) {
		try {
			List<Long> planMacroIds = Util.stringListToLongList(ids);
			
			if (planMacroIds.isEmpty()) {
				this.fail("Não há planos selecionados");
				return;
			}

			LOGGER.infof("Starting export company '%s'...", this.domain.getCompany().getName());
			this.response.setHeader("Content-Disposition", String.format("attachment; filename=plans-%d-%s.fbk",
					domain.getCompany().getId(), LocalDateTime.now().toString()));
			this.response.setContentType("application/octet-stream");
		
			this.dbbackup.export(this.domain.getCompany(), this.response.getOutputStream(), planMacroIds);
		} catch (Throwable ex) {
			LOGGER.error("Unexpected runtime error", ex);
			this.response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
			this.result.nothing();
		}
	}

	
	/**
	 * Restaura tabelas a partir de um arquivo
	 *         
	 * @param file
	 * 		arquivo para restore
	 *  
	 * @param id
	 * 		id company
	 */
	@Post("api/company/fbkupload")
	@Permissioned(value=AccessLevels.COMPANY_ADMIN, permissions= {RestoreDataPermission.class})
	@UploadSizeLimit(fileSizeLimit = 100 * 1024 * 1024, sizeLimit = 100 * 1024 * 1024)
	public void  fbkupload(UploadedFile file) {
		if (file == null) {
			this.fail("upload falhou");
		}else if (BackupAndRestoreController.file != null) {
			this.fail("processo de importação já em andamento");
		} else { 
			try {
				BackupAndRestoreController.file=file;
				this.success("upload completo.");
			} catch (IllegalArgumentException ex) {
				this.fail(ex.getMessage());
			} catch (Throwable ex) {
				LOGGER.error("IO error", ex);
				this.fail("Erro inesperado: " + ex.getMessage());
			}
		}
	}
	

	/**
	 * Restaura tabelas a partir de um arquivo
	 *         
	 */
	@Post("api/company/restore")
	@Permissioned(value=AccessLevels.COMPANY_ADMIN, permissions= {RestoreDataPermission.class})
	public void  restore() {
		if (BackupAndRestoreController.file == null) {
			this.fail("arquivo não especificado");
			return;
		}
		
		if(this.domain == null || this.domain.getCompany() == null) {
			BackupAndRestoreController.file = null;
			this.fail("Instituição não definida");
			return;
		}
		
		
		try {		
			LOGGER.infof("Starting restoration for company '%s'...", this.domain.getCompany().getName());
			dbbackup.restore(BackupAndRestoreController.file);
			LOGGER.infof("Done restoration for company '%s'.", this.domain.getCompany().getName());
			
			BackupAndRestoreController.file = null;
			
			this.success("Dados importados com sucesso.");
		} catch (Throwable ex) {
			BackupAndRestoreController.file = null;
			LOGGER.error("Unexpected runtime error", ex);
			this.fail("Erro inesperado: " + ex.getMessage());
		}
	}

	/**
	 * Estado do upload atual
	 * 
	 */
	@Get("api/company/state")
	@Permissioned(value=AccessLevels.COMPANY_ADMIN, permissions= {RestoreDataPermission.class})
	public void  state() {
		try {
			String  porcent =String.valueOf(dbbackup.getPorcentagem());
			
			if (dbbackup.getPorcentagem()==100) {
				dbbackup.resetQuantity();
			}
			this.success(porcent);
		} catch (Throwable ex) {
			LOGGER.error("Unexpected runtime error", ex);
			//this.fail("Erro inesperado: " + ex.getMessage());
			this.success("-1");
		}
	}
	
	
	/**
	 * Upload de arquivo local.
	 * 
	 * @param void.
	 * @return String Url do novo link do arquivo.
	 */
	/**
	 * Recebe um anexo da instituição atual.
	 */
	@Post("api/file/uploadlocal")
	@NoCache
	@UploadSizeLimit(fileSizeLimit = ArchiveBS.MAX_FILE_SIZE, sizeLimit = ArchiveBS.MAX_FILE_SIZE + 64 * 1024)
	@Permissioned
	public void uploadFile(UploadedFile file) {
		try {
			if (file == null) {
				this.fail("Nenhum arquivo foi enviado.");
				return;
			}
			this.success(this.archiveBS.store(file));
		} catch (IllegalArgumentException ex) {
			this.fail(ex.getMessage());
		} catch (Throwable ex) {
			LOGGER.error("Erro ao gravar o anexo.", ex);
			this.fail("Não foi possível gravar o arquivo.");
		}
	}

	/**
	 * Leitura de arquivo local.
	 * 
	 * @param Id do arquivo.
	 * 
	 */
	/**
	 * Entrega um anexo da instituição atual, sempre como download.
	 */
	@Get("api/file/{id}")
	@NoCache
	@Permissioned
	public void readFile(@NotNull Long id) {
		try {
			Archive archive = this.archiveBS.retrieve(id);
			File content = archive == null ? null : this.archiveBS.fileOf(archive);
			if (content == null || !content.isFile()) {
				this.result.notFound();
				return;
			}
			String name = URLEncoder.encode(archive.getName(), "UTF-8").replace("+", "%20");
			this.response.setContentType("application/octet-stream");
			this.response.setHeader("X-Content-Type-Options", "nosniff");
			this.response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''" + name);
			this.response.setHeader("Content-Length", String.valueOf(content.length()));
			Files.copy(content.toPath(), this.response.getOutputStream());
			this.response.getOutputStream().close();
			this.result.nothing();
		} catch (Throwable ex) {
			LOGGER.error("Erro ao ler o anexo.", ex);
			this.fail("Não foi possível abrir o arquivo.");
		}
	}

}
