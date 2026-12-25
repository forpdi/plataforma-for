package org.forpdi.core.company;


import org.forpdi.core.abstractions.AbstractController;
import org.forpdi.core.abstractions.BusinessRuleException;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.util.List;

import jakarta.inject.Inject;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.NotNull;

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
import br.com.caelum.vraptor.boilerplate.NoCache;
import br.com.caelum.vraptor.observer.upload.UploadSizeLimit;
import br.com.caelum.vraptor.observer.upload.UploadedFile;

@Controller
public class BackupAndRestoreController extends AbstractController  {

	@Inject private BackupAndRestoreHelper dbbackup;
	@Inject private ArchiveBS archiveBS;
	@Inject @Current private CompanyDomain domain;
	
	@Inject private RestoreUpload upload;
	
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

			this.dbbackup.requireOwnPlans(planMacroIds);
			LOGGER.infof("Starting export company '%s'...", this.domain.getCompany().getName());
			ByteArrayOutputStream backup = new ByteArrayOutputStream(); // um erro no meio não pode gerar um arquivo que pareça inteiro
			this.dbbackup.export(this.domain.getCompany(), backup, planMacroIds);
			this.response.setHeader("Content-Disposition", String.format("attachment; filename=plans-%d-%s.fbk",
					domain.getCompany().getId(), LocalDateTime.now().toString()));
			this.response.setContentType("application/octet-stream");
		
			this.response.setContentLength(backup.size());
			backup.writeTo(this.response.getOutputStream());
			this.result.nothing();
		} catch (Throwable ex) {
			LOGGER.error("Unexpected runtime error", ex);
			if (this.response.isCommitted()) {
				this.result.nothing();
				return;
			}
			this.fail("Não foi possível exportar os planos.");
		}
	}

	
	/**
	 * Recebe o arquivo de backup, que fica guardado na sessão até a chamada de {@link #restore()}.
	 *         
	 * @param file
	 * 		arquivo para restore
	 */
	@Post("api/company/fbkupload")
	@Permissioned(value=AccessLevels.COMPANY_ADMIN, permissions= {RestoreDataPermission.class})
	@UploadSizeLimit(fileSizeLimit = 10 * 1024 * 1024, sizeLimit = 10 * 1024 * 1024) // o mesmo do Apache e do WildFly
	public void  fbkupload(UploadedFile file) {
		if (file == null) {
			this.fail("upload falhou");
			return;
		}
		if (this.domain == null) {
			this.fail("Instituição não definida");
			return;
		}
		try {
			this.upload.store(file.getFile(), this.domain.getCompany().getId());
			this.success("upload completo.");
		} catch (Throwable ex) {
			LOGGER.error("Erro ao receber o arquivo de backup.", ex);
			this.fail("Não foi possível receber o arquivo.");
		}
	}
	

	/**
	 * Restaura tabelas a partir do arquivo enviado antes pelo mesmo usuário
	 *         
	 */
	@Post("api/company/restore")
	@Permissioned(value=AccessLevels.COMPANY_ADMIN, permissions= {RestoreDataPermission.class})
	public void  restore() {
		File backup = this.domain == null ? null : this.upload.take(this.domain.getCompany().getId());
		if (backup == null) {
			this.fail("arquivo não especificado");
			return;
		}
		try (InputStream content = new FileInputStream(backup)) {
			LOGGER.infof("Starting restoration for company '%s'...", this.domain.getCompany().getName());
			this.dbbackup.restore(content);
			LOGGER.infof("Done restoration for company '%s'.", this.domain.getCompany().getName());
			this.success("Dados importados com sucesso.");
		} catch (BusinessRuleException ex) {
			this.fail(ex);
		} catch (Throwable ex) {
			LOGGER.error("Erro ao restaurar o backup.", ex);
			this.fail("Não foi possível importar os dados. Nenhuma alteração foi feita.");
		} finally {
			backup.delete();
		}
	}

	/**
	 * Estado do upload atual
	 * 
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
		} catch (BusinessRuleException ex) {
			this.fail(ex);
		} catch (Throwable ex) {
			LOGGER.error("Erro ao gravar o anexo.", ex);
			this.fail("Não foi possível gravar o arquivo.");
		}
	}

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
