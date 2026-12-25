package org.forpdi.core.user;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;

import org.forpdi.core.user.authz.PublicAccess;
import java.net.UnknownHostException;
import org.apache.commons.fileupload.FileUploadException;

import com.controladora.base.Controladora;
import jakarta.inject.Inject;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.NotNull;
import org.apache.commons.mail.EmailException;
import org.forpdi.core.abstractions.AbstractController;
import org.forpdi.core.abstractions.BusinessRuleException;
import org.forpdi.core.bean.SessionInfo;
import org.forpdi.core.company.CompanyDomain;
import org.forpdi.core.company.CompanyUser;
import org.forpdi.core.event.Current;
import org.forpdi.core.notification.NotificationBS;
import org.forpdi.core.notification.NotificationSetting;
import org.forpdi.core.notification.NotificationType;
import org.forpdi.core.user.auth.PasswordHasher;
import org.forpdi.core.user.auth.PasswordPolicy;
import org.forpdi.core.user.auth.AccessAttempts;
import org.forpdi.core.user.auth.SecureTokens;
import org.forpdi.core.user.auth.UserAccessToken;
import org.forpdi.core.user.auth.UserSession;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.core.user.authz.Permissioned;
import org.forpdi.core.user.authz.UserPermission;
import org.forpdi.core.user.authz.permission.ManageUsersPermission;
import org.forpdi.core.user.authz.permission.ViewUsersPermission;
import org.forpdi.planning.permissions.PermissionDTO;
import org.forpdi.planning.structure.StructureBS;
import org.forpdi.core.utils.BrazilianDate;
import org.forpdi.system.IndexController;
import jakarta.validation.constraints.NotEmpty;

import br.com.caelum.vraptor.Consumes;
import br.com.caelum.vraptor.Controller;
import br.com.caelum.vraptor.Delete;
import br.com.caelum.vraptor.Get;
import br.com.caelum.vraptor.Post;
import br.com.caelum.vraptor.boilerplate.NoCache;
import br.com.caelum.vraptor.boilerplate.bean.PaginatedList;
import br.com.caelum.vraptor.boilerplate.util.GeneralUtils;

/**
 * @author Renato R. R. de Oliveira
 */
@Controller
public class UserController extends AbstractController {

	private static final int MAX_IMPORTED_USERS = 500;
	private static final String ACCOUNT_DENIED =
			"Só o próprio usuário pode alterar esta conta: ela pertence a outra instituição ou tem mais permissões que a sua.";

	@Inject
	@Current
	private CompanyDomain domain;
	@Inject
	private UserBS bs;
	@Inject
	private UserAccessPolicy policy;
	@Inject
	private AccessAttempts attempts;
	@Inject
	private StructureBS sbs;
	@Inject
	private UserSession userSession;
	@Inject
	private HttpServletRequest request;
	@Inject
	private NotificationBS notificationBS;

	/**
	 * Convida um usuário para a instituição atual.
	 */
	@Post("/api/user")
	@Consumes
	@NoCache
	@Permissioned(value = AccessLevels.COMPANY_ADMIN, permissions = { ManageUsersPermission.class,
			org.forrisco.core.authz.permissions.ManageUsersPermission.class })
	public void save(@NotEmpty String name, @NotEmpty String email, Integer accessLevel) {
		try {
			if (!this.canAddUser(email, accessLevel)) {
				return;
			}
			this.success(this.profileOf(this.bs.inviteUser(name, email, accessLevel)));
		} catch (Throwable e) {
			LOGGER.error("Erro ao convidar o usuário.", e);
			this.fail("Não foi possível convidar o usuário.");
		}
	}

	/** Onde vale a senha definida por quem está autenticado. */
	private Long passwordCompany() {
		return this.policy.isSystemAdmin() ? User.OWN_PASSWORD : this.domain.getCompany().getId();
	}

	private boolean canAddUser(String email, Integer accessLevel) {
		if (this.domain == null) {
			this.fail("Você só pode cadastrar usuários estando em um domínio de uma instituição.");
			return false;
		}
		if (accessLevel == null || accessLevel >= AccessLevels.SYSTEM_ADMIN.getLevel()
				|| !this.policy.canGrantLevel(accessLevel)) {
			this.fail("Você não pode conceder este nível de acesso.");
			return false;
		}
		User existent = this.bs.existsByEmail(email);
		if (existent == null && this.bs.existsBySimilarEmail(email) != null) {
			this.fail("Já existe uma conta com um e-mail quase igual, com outros acentos. Confira o endereço.");
			return false;
		}
		if (existent != null && existent.getAccessLevel() >= AccessLevels.SYSTEM_ADMIN.getLevel()
				&& !this.policy.isSystemAdmin()) {
			this.fail("Este usuário não pode ser vinculado à instituição.");
			return false;
		}
		if (existent != null && !existent.isActive() && !existent.isDeleted() && this.isBlockedHere(existent)) {
			this.fail("Este usuário já foi convidado e está bloqueado. Desbloqueie-o antes de enviar outro convite.");
			return false;
		}
		return true;
	}
	
	private boolean isBlockedHere(User user) {
		CompanyUser link = this.bs.retrieveCompanyUser(user, this.domain.getCompany());
		return link != null && link.isBlocked();
	}

	/**
	 * Cadastra um usuário já ativo na instituição atual.
	 */
	@Post("/api/user/register")
	@Consumes
	@NoCache
	@Permissioned(value = AccessLevels.COMPANY_ADMIN, permissions = { ManageUsersPermission.class,
			org.forrisco.core.authz.permissions.ManageUsersPermission.class })
	public void register(@NotEmpty String name, @NotEmpty String email, @NotEmpty String password, Integer accessLevel) {
		try {
			if (!this.canAddUser(email, accessLevel)) {
				return;
			}
			String passwordError = PasswordPolicy.validate(password);
			if (passwordError != null) {
				this.fail(passwordError);
				return;
			}
			this.success(this.profileOf(this.bs.registerUser(name, email, password, accessLevel, this.passwordCompany())));
		} catch (Throwable e) {
			LOGGER.error("Erro ao cadastrar o usuário.", e);
			this.fail("Não foi possível cadastrar o usuário.");
		}
	}

	/**
	 * Atualiza um campo do usuário.
	 */
	@Post("/api/user/{id}/update/field")
	@Consumes
	@NoCache
	@Permissioned(value = AccessLevels.COMPANY_ADMIN, permissions = { ManageUsersPermission.class,
			org.forrisco.core.authz.permissions.ManageUsersPermission.class })
	public void updateUserField(@NotNull Long id, String field, String value) {
		try {
			User user = this.bs.exists(id, User.class);
			if (!this.policy.canManage(user)) {
				this.result.notFound();
				return;
			}
			if ("accessLevel".equals(field)) {
				CompanyUser companyUser = this.domain == null ? null
						: this.bs.retrieveCompanyUser(user, this.domain.getCompany());
				if (companyUser == null) {
					this.result.notFound();
					return;
				}
				int level = Integer.parseInt(value);
				if (this.policy.isSelf(user) || level >= AccessLevels.SYSTEM_ADMIN.getLevel()
						|| !this.policy.canGrantLevel(level)) {
					this.fail("Você não pode conceder este nível de acesso.");
					return;
				}
				companyUser.setAccessLevel(level);
				this.bs.persist(companyUser);
				this.success();
				return;
			}
			if (!this.policy.canEditAccount(user)) {
				this.fail(ACCOUNT_DENIED);
				return;
			}
			if ("name".equals(field)) {
				user.setName(value);
			} else if ("department".equals(field)) {
				user.setDepartment(value);
			} else if ("phone".equals(field)) {
				user.setPhone(value);
			} else if ("cellphone".equals(field)) {
				user.setCellphone(emptyToNull(value));
			} else if ("birthdate".equals(field)) {
				user.setBirthdate(BrazilianDate.parse(value));
			} else {
				this.fail("Campo inválido.");
				return;
			}
			this.bs.persist(user);
			this.success();
		} catch (BusinessRuleException e) {
			this.fail(e);
		} catch (Throwable e) {
			LOGGER.error("Erro ao atualizar o usuário.", e);
			this.fail("Não foi possível atualizar o usuário.");
		}
	}

	/**
	 * Reenvia o convite para quem ainda não concluiu o cadastro.
	 */
	@Post("/api/user/{id}/reinvite")
	@Consumes
	@NoCache
	@Permissioned(value = AccessLevels.COMPANY_ADMIN, permissions = { ManageUsersPermission.class,
			org.forrisco.core.authz.permissions.ManageUsersPermission.class })
	public void resendInvitation(@NotNull Long id) {
		try {
			User user = this.bs.exists(id, User.class);
			if (this.domain == null || !this.policy.canManage(user)) {
				this.result.notFound();
				return;
			}
			if (user.isActive()) {
				this.fail("Este usuário já concluiu o cadastro.");
				return;
			}
			if (this.isBlockedHere(user)) {
				this.fail("Este usuário está bloqueado. Desbloqueie-o antes de reenviar o convite.");
				return;
			}
			this.bs.sendInvitationEmail(user);
			this.success("Convite reenviado com sucesso.");
		} catch (Throwable e) {
			LOGGER.error("Erro ao reenviar o convite.", e);
			this.fail("Não foi possível reenviar o convite.");
		}
	}

	/**
	 * Atualiza os dados do próprio usuário.
	 */
	@Post("/api/user/profile")
	@Consumes
	@NoCache
	@Permissioned
	public void updateProfile(User user, String passwordCurrent, String passwordNew, String passwordNewTo) {
		try {
			User existent = this.bs.exists(this.userSession.getUser().getId(), User.class);
			boolean changePassword = passwordCurrent != null && passwordNew != null && passwordNewTo != null;
			boolean changeEmail = !existent.getEmail().equalsIgnoreCase(user.getEmail());
			if (!this.attempts.startProfileChange(existent)) {
				this.fail("Muitas tentativas. Aguarde alguns minutos e tente novamente.");
				return;
			}
			String error = this.duplicatedField(user, existent);
			if (error == null) {
				this.attempts.profileChangeAccepted(existent);
			}
			if (error == null && changeEmail && GeneralUtils.isEmpty(passwordCurrent)) {
				error = "Informe a senha atual para trocar o e-mail.";
			}
			if (error == null && changeEmail && !existent.hasOwnPassword()
					&& this.bs.countCompanies(existent) > 1) {
				// Quem definiu a senha poderia assumir a conta e entrar nas outras instituições.
				error = "Antes de trocar o e-mail, saia e crie uma nova senha em \"Esqueceu sua senha?\".";
			}
			if (error == null && (changePassword || changeEmail)) {
				error = this.confirmPassword(existent, passwordCurrent);
			}
			if (error == null && changePassword) {
				error = passwordNew.equals(passwordNewTo) ? PasswordPolicy.validate(passwordNew)
						: "Você deve inserir a mesma senha duas vezes para confirmá-la.";
			}
			if (error != null) {
				this.fail(error);
				return;
			}
			this.copyPersonalData(user, existent);
			existent.setCpf(emptyToNull(user.getCpf()));
			this.bs.changeEmail(user.getEmail(), existent);
			if (changePassword) {
				// Encerra as outras sessões e mantém a atual com um token novo.
				this.bs.changePassword(passwordNew, existent);
				this.userSession.login(this.bs.createToken(existent));
			}
			this.success(this.profileOf(existent));
		} catch (Throwable e) {
			LOGGER.error("Erro ao atualizar o perfil.", e);
			this.fail("Não foi possível atualizar o perfil.");
		}
	}

	/** Confere a senha de quem já entrou, com o mesmo limite de tentativas do login. */
	private String confirmPassword(User user, String password) {
		if (!this.attempts.startLogin(user.getEmail())) {
			return "Muitas tentativas de acesso. Aguarde alguns minutos e tente novamente.";
		}
		if (this.bs.authenticate(user.getEmail(), password) == null) {
			return "Sua senha atual está incorreta";
		}
		this.attempts.loginSucceeded(user);
		return null;
	}

	private void copyPersonalData(User source, User target) {
		target.setName(source.getName());
		target.setBirthdate(source.getBirthdate());
		target.setCellphone(emptyToNull(source.getCellphone()));
		target.setPhone(source.getPhone());
		target.setDepartment(source.getDepartment());
	}

	private static String emptyToNull(String value) {
		return GeneralUtils.isEmpty(value) ? null : value;
	}

	/** Verifica se e-mail, CPF ou celular pertencem a outra conta. */
	private String duplicatedField(User data, User owner) {
		if (GeneralUtils.isEmpty(data.getEmail())) {
			return "O e-mail é obrigatório.";
		}
		if (this.belongsToAnother(this.bs.existsBySimilarEmail(data.getEmail()), owner)) {
			return "Verifique se o campo E-MAIL já está cadastrado no sistema";
		}
		if (!GeneralUtils.isEmpty(data.getCpf())
				&& this.belongsToAnother(this.bs.existsByCpf(data.getCpf()), owner)) {
			return "Verifique se o campo CPF já está cadastrado no sistema";
		}
		if (!GeneralUtils.isEmpty(data.getCellphone())
				&& this.belongsToAnother(this.bs.existsByCellphone(data.getCellphone()), owner)) {
			return "Verifique se o campo CELULAR já está cadastrado no sistema";
		}
		return null;
	}

	private boolean belongsToAnother(User found, User owner) {
		return found != null && !found.getId().equals(owner.getId());
	}

	/**
	 * Edita outro usuário da instituição atual: o nível de acesso e, se a conta não
	 * pertencer a mais nenhuma instituição, os dados pessoais e a senha.
	 */
	@Post("/api/user/editUser")
	@Consumes
	@NoCache
	@Permissioned(value = AccessLevels.COMPANY_ADMIN, permissions = { ManageUsersPermission.class,
			org.forrisco.core.authz.permissions.ManageUsersPermission.class })
	public void editUser(User user, String passwordNew) {
		try {
			User existent = user == null ? null : this.bs.exists(user.getId(), User.class);
			if (this.domain == null || !this.policy.canManage(existent)) {
				this.result.notFound();
				return;
			}
			CompanyUser companyUser = this.bs.retrieveCompanyUser(existent, this.domain.getCompany());
			boolean changeAccessLevel = existent.accessLevelIn(companyUser) != user.getAccessLevel();
			boolean changePassword = passwordNew != null && !passwordNew.trim().isEmpty();
			boolean editAccount = this.policy.canEditAccount(existent);

			String error = this.duplicatedField(user, existent);
			if (error == null && changeAccessLevel
					&& (this.policy.isSelf(existent) || !this.policy.canGrantLevel(user.getAccessLevel()))) {
				error = "Você não pode conceder este nível de acesso.";
			}
			if (error == null && this.policy.isSelf(existent)
					&& (changePassword || !existent.getEmail().equalsIgnoreCase(user.getEmail()))) {
				error = "Troque o seu e-mail e a sua senha na página do seu perfil, que confere a senha atual.";
			}
			if (error == null && changePassword) {
				error = editAccount ? PasswordPolicy.validate(passwordNew) : ACCOUNT_DENIED;
			}
			if (error != null) {
				this.fail(error);
				return;
			}
			if (editAccount) {
				this.copyPersonalData(user, existent);
				if (this.policy.isSystemAdmin() || this.policy.isSelf(existent)) {
					existent.setCpf(emptyToNull(user.getCpf()));
					this.bs.changeEmail(user.getEmail(), existent);
				}
				if (this.policy.isSystemAdmin()) {
					boolean systemAdmin = user.getAccessLevel() >= AccessLevels.SYSTEM_ADMIN.getLevel();
					existent.setAccessLevel((systemAdmin ? AccessLevels.SYSTEM_ADMIN : AccessLevels.NONE).getLevel());
				}
				this.bs.persist(existent);
			}
			if (companyUser == null) {
				this.bs.linkToCurrentCompany(existent, user.getAccessLevel());
				companyUser = this.bs.retrieveCompanyUser(existent, this.domain.getCompany());
			}
			companyUser.setAccessLevel(user.getAccessLevel());
			this.bs.persist(companyUser);
			if (changePassword) {
				existent.setPasswordCompany(this.passwordCompany());
				this.bs.changePassword(passwordNew, existent);
			}
			if (changeAccessLevel) {
				this.notifyAccessLevelChange(existent, companyUser);
			}
			this.success(this.profileOf(existent));
		} catch (Throwable e) {
			LOGGER.error("Erro ao editar o usuário.", e);
			this.fail("Não foi possível editar o usuário.");
		}
	}

	private void notifyAccessLevelChange(User user, CompanyUser companyUser) throws EmailException {
		int setting = companyUser.getNotificationSetting();
		boolean byEmail = setting == NotificationSetting.DEFAULT.getSetting()
				|| setting == NotificationSetting.RECEIVE_ALL_BY_EMAIL.getSetting();
		if (!byEmail && setting != NotificationSetting.DO_NOT_RECEIVE_EMAIL.getSetting()) {
			return;
		}
		String url = this.domain.getBaseUrl() + "/#/users/profilerUser/" + user.getId();
		String level = this.notificationBS.getAccessLevelText(companyUser);
		this.notificationBS.sendNotification(NotificationType.ACCESSLEVEL_CHANGED, level, null, user.getId(), url);
		if (byEmail) {
			this.notificationBS.sendNotificationEmail(NotificationType.ACCESSLEVEL_CHANGED, level, "", user, url);
		}
	}

	/**
	 * Atualiza a foto do próprio usuário.
	 */
	@Post("/api/user/picture")
	@Consumes
	@NoCache
	@Permissioned
	public void updatePictureUser(User user, String url) {
		this.updatePicture(this.userSession.getUser(), url);
	}

	private void updatePicture(User target, String url) {
		try {
			if (!new Controladora(this.request.getServletContext()).isUploadedFile(url)) {
				this.fail("Imagem Inválida.");
				return;
			}
			User existent = this.bs.exists(target.getId(), User.class);
			existent.setPicture(url);
			this.bs.persist(existent);
			this.success(this.profileOf(existent));
		} catch (Throwable e) {
			LOGGER.error("Erro ao atualizar a foto.", e);
			this.fail("Não foi possível atualizar a foto.");
		}
	}

	/**
	 * Atualiza a foto de outro usuário.
	 */
	@Post("/api/user/pictureEditUser")
	@Consumes
	@NoCache
	@Permissioned(value = AccessLevels.COMPANY_ADMIN, permissions = { ManageUsersPermission.class,
			org.forrisco.core.authz.permissions.ManageUsersPermission.class })
	public void updatePictureEditUser(User user, String url) {
		User existent = user == null ? null : this.bs.exists(user.getId(), User.class);
		if (!this.policy.canEditAccount(existent)) {
			this.result.notFound();
			return;
		}
		this.updatePicture(existent, url);
	}

	/**
	 * Autentica o usuário na instituição atual.
	 */
	@Post("/api/user/login")
	@Consumes
	@NoCache
	@PublicAccess
	public void login(@NotEmpty(message = "email.notempty") String email,
			@NotEmpty(message = "password.notempty") String password) {
		try {
			if (!this.attempts.startLogin(email)) {
				this.fail("Muitas tentativas de acesso. Aguarde alguns minutos e tente novamente.");
				return;
			}
			User user = this.bs.authenticate(email, password);
			if (user == null) {
				this.fail("E-mail e/ou senha inválido(s).");
				return;
			}
			this.attempts.loginSucceeded(user);
			String passwordToken = this.bs.requirePasswordChange(user, password);
			if (passwordToken != null) {
				this.success(new HashMap<>(Collections.singletonMap("passwordToken", passwordToken)));
				return;
			}
			if (user.getAccessLevel() < AccessLevels.SYSTEM_ADMIN.getLevel()) {
				if (this.domain == null) {
					this.fail("Este endereço foi desativado. Entre em contato com o administrador da instituição para mais informações.");
					return;
				}
				CompanyUser companyUser = this.bs.retrieveCompanyUser(user, this.domain.getCompany());
				if (companyUser == null) {
					this.fail("Usuário não cadastrado nesse domínio.");
					return;
				}
				if (companyUser.isBlocked()) {
					this.fail("Este usuário foi bloqueado. Entre em contato com o administrador do sistema.");
					return;
				}
				if (!this.bs.hasProvedIdentity(companyUser)) {
					this.fail("Para entrar nesta instituição, confirme que a conta é sua: use \"Esqueceu sua senha?\" e crie uma nova senha.");
					return;
				}
			}
			this.userSession.login(this.bs.createToken(user));
			if (!this.userSession.isLogged()) {
				this.fail("Este usuário não tem acesso a esta instituição.");
				return;
			}
			this.bs.confirmCurrentCompany(user);
			this.success(new SessionInfo(this.userSession));
		} catch (Throwable e) {
			LOGGER.error("Erro no login.", e);
			this.fail("Não foi possível efetuar o login.");
		}
	}

	/**
	 * Efetua logout do usuário.
	 * 
	 * @param void.
	 * @return void.
	 * 
	 */
	@Post("/api/user/logout")
	@NoCache
	@PublicAccess
	public void logoutAjax() {
		try {
			// Ajax logout
			this.userSession.logout();
			this.success();
		} catch (Throwable e) {
			LOGGER.error("Unexpected runtime error", e);
			this.fail(e);
		}
	}

	/**
	 * Efetua logout do usuário.
	 * 
	 * @param void.
	 * @return void.
	 */


	/**
	 * Verificar se usuário está logado.
	 * 
	 * @param void
	 * @return Token do usuário que está logado.
	 */
	@Get("/api/user/isLogged")
	@NoCache
	@PublicAccess
	public void isLogged() {
		if (this.userSession.isLogged()) {
			this.success();
		} else {
			this.fail();
		}
	}

	/**
	 * Criar sessão.
	 * 
	 * @param void
	 * @return Sessão criada.
	 */
	/**
	 * Retorna os dados da sessão atual, restaurada pelo cookie de acesso se necessário.
	 */
	@Get("/api/user/session")
	@NoCache
	@PublicAccess
	public void fetchSession() {
		if (this.userSession.isLogged()) {
			this.success(new SessionInfo(this.userSession));
		} else {
			this.fail("Não há usuário autenticado.");
		}
	}

	/**
	 * Envia o link de recuperação de senha. A resposta é a mesma quando o e-mail
	 * não existe, para não revelar quem tem cadastro.
	 */
	@Post("/api/user/recover")
	@Consumes
	@NoCache
	@PublicAccess
	public void requestRecover(String email) {
		try {
			User user = this.attempts.startRecovery(email) && this.domain != null ? this.bs.existsByEmail(email) : null;
			if (user != null && !user.isDeleted() && user.isActive()) {
				CompanyUser companyUser = this.bs.retrieveCompanyUser(user, this.domain.getCompany());
				if (companyUser != null && !companyUser.isBlocked()) {
					this.bs.sendRecoverEmail(user);
				}
			}
			this.success("Se o e-mail estiver cadastrado, você receberá as instruções para recuperar a senha.");
		} catch (Throwable ex) {
			LOGGER.error("Erro ao solicitar a recuperação de senha.", ex);
			this.fail("Não foi possível solicitar a recuperação de senha.");
		}
	}

	/**
	 * Registrar usuário.
	 * 
	 * @param user
	 *            Usuário que será registrado.
	 * @param birthdate
	 *            Data de nascimento do usuário.
	 * @param token
	 *            Token de identificação do usuário.
	 */
	@Post("/api/user/register/{token}")
	@Consumes("application/json")
	@NoCache
	@PublicAccess
	public void registerUser(User user, String birthdate, String token) {
		try {
			User existent = this.bs.existsByInviteToken(token);
			String passwordError = PasswordPolicy.validate(user.getPassword());
			if (GeneralUtils.isInvalid(existent)) {
				this.fail("Token de registro inválida.");
			} else if (passwordError != null) {
				this.fail(passwordError);
			} else if (!this.attempts.startProfileChange(existent)) {
				this.fail("Muitas tentativas. Aguarde alguns minutos e tente novamente.");
			} else {
				User userRetrieveCpf = null;
				User userRetrieveCellphone = null;

				userRetrieveCpf = bs.existsByCpf(user.getCpf());
				userRetrieveCellphone = bs.existsByCellphone(user.getCellphone());

				boolean exists = false;
				String msgError = "";

				if (userRetrieveCpf != null) {
					exists = true;
					msgError = "CPF ";
				}
				if (userRetrieveCellphone != null) {
					exists = true;
					msgError += "CELULAR";
				}

				if (!exists) {
					this.attempts.profileChangeAccepted(existent);
					existent.setName(user.getName());
					existent.setCpf(emptyToNull(user.getCpf()));
					existent.setCellphone(emptyToNull(user.getCellphone()));
					existent.setPhone(user.getPhone());
					existent.setDepartment(user.getDepartment());
					existent.setBirthdate(BrazilianDate.parse(birthdate));
					existent.setPassword(PasswordHasher.hash(user.getPassword()));
					existent.setPasswordCompany(User.OWN_PASSWORD);
					existent.setEmailVerified(true); // o link do convite só chega por e-mail
					existent.setActive(true);
					existent.setInviteToken(null);
					existent.setInviteExpiration(null);

					this.bs.persist(existent);
					this.notificationBS.sendNotificationEmail(NotificationType.WELCOME, "", "", existent, null);
					this.success(this.profileOf(existent));
				} else {
					this.fail(msgError);
				}
			}
		} catch (Throwable ex) {
			LOGGER.errorf(ex, "Unexpected error occurred.");
			this.fail(ex);
		}
	}

	/**
	 * Verificar validade de token de acesso do usuário.
	 * 
	 * @param token
	 *            Token para validação.
	 * @return Mensagem feedback do usuário.
	 */
	@Get("/api/user/register/{token}")
	@NoCache
	@PublicAccess
	public void canRegister(String token) {
		try {
			User user = this.bs.existsByInviteToken(token);
			if (user == null && this.bs.renewOldInvitation(token)) {
				this.fail("Este convite é de uma versão anterior do sistema. Enviamos um novo link para o seu e-mail.");
			} else if (user == null) {
				this.fail("Token de registro inválida.");
			} else {
				this.success();
			}
		} catch (Throwable ex) {
			LOGGER.errorf(ex, "Unexpected error occurred.");
			this.fail(ex);
		}
	}

	/**
	 * Alterar password.
	 * 
	 * @param password
	 *            Password novo.
	 * @param token
	 *            Token de identificação do usuário para trocar o password.
	 */
	@Post("/api/user/reset/{token}")
	@Consumes
	@NoCache
	@PublicAccess
	public void resetUserPassword(String password, String token) {
		try {
			String passwordError = PasswordPolicy.validate(password);
			UserRecoverRequest recovery = this.bs.retrieveRecoverRequest(token);
			if (passwordError != null) {
				this.fail(passwordError);
			} else if (this.bs.resetPassword(password, token)) {
				this.attempts.passwordReset(recovery.getUser());
				this.success();
			} else {
				this.fail("Token de recuperação inválida ou expirada.");
			}
		} catch (Throwable ex) {
			LOGGER.errorf(ex, "Unexpected error occurred.");
			this.fail(ex);
		}
	}

	/**
	 * Requisição para recuperar usuário.
	 * 
	 * @param token
	 *            Token de identificação do usuário a ser recuperado.
	 * @return UserRecoverRequest Requisição realizada.
	 * 
	 */
	@Get("/api/user/reset/{token}")
	@NoCache
	@PublicAccess
	public void canReset(String token) {
		try {
			UserRecoverRequest req = this.bs.retrieveRecoverRequest(token);
			if (req == null) {
				this.fail("Token de recuperação inválida ou expirada.");
			} else {
				this.success();
			}
		} catch (Throwable ex) {
			LOGGER.errorf(ex, "Unexpected error occurred.");
			this.fail(ex);
		}
	}

	/**
	 * Retorna um usuário da instituição atual.
	 */
	@Get("/api/user/{id}")
	@NoCache
	@Permissioned(value = AccessLevels.MANAGER, permissions = { ManageUsersPermission.class, ViewUsersPermission.class,
			org.forrisco.core.authz.permissions.ManageUsersPermission.class,
			org.forrisco.core.authz.permissions.ViewUsersPermission.class })
	public void retrieveUsers(@NotNull Long id) {
		try {
			User user = this.bs.exists(id, User.class);
			if (!this.policy.isMember(user)) {
				this.result.notFound();
				return;
			}
			this.success(this.profileOf(user));
		} catch (Throwable ex) {
			LOGGER.error("Erro ao recuperar o usuário.", ex);
			this.fail("Não foi possível recuperar o usuário.");
		}
	}

	/**
	 * Lista os usuários da instituição atual. Quem não administra usuários recebe
	 * apenas os dados necessários para escolher um responsável.
	 */
	@Get("/api/user")
	@NoCache
	@Permissioned
	public void listUsers(Integer page, Integer pageSize) {
		try {
			PaginatedList<UserProfile> users = this.bs.listFromCurrentCompany(page, pageSize,
					this.canViewUsers() ? this.userSession : null);
			this.success(users.getList(), users.getTotal());
		} catch (Throwable ex) {
			LOGGER.error("Erro ao listar os usuários.", ex);
			this.fail("Não foi possível listar os usuários.");
		}
	}

	/** Perfil do usuário. Só chame para o próprio usuário ou para quem administra usuários. */
	private UserProfile profileOf(User user) {
		CompanyUser companyUser = this.domain == null ? null
				: this.bs.retrieveCompanyUser(user, this.domain.getCompany());
		return this.policy.canViewPersonalData(user) ? UserProfile.full(user, companyUser)
				: UserProfile.restricted(user, companyUser);
	}

	private boolean canViewUsers() {
		List<String> permissions = this.userSession.getPermissions();
		return this.userSession.getAccessLevel() >= AccessLevels.MANAGER.getLevel()
				|| permissions.contains(ManageUsersPermission.class.getCanonicalName())
				|| permissions.contains(ViewUsersPermission.class.getCanonicalName())
				|| permissions.contains(
						org.forrisco.core.authz.permissions.ManageUsersPermission.class.getCanonicalName())
				|| permissions.contains(
						org.forrisco.core.authz.permissions.ViewUsersPermission.class.getCanonicalName());
	}

	/**
	 * Remove um usuário da instituição atual.
	 */
	@Delete("/api/user/{id}")
	@NoCache
	@Permissioned(value = AccessLevels.COMPANY_ADMIN, permissions = { ManageUsersPermission.class,
			org.forrisco.core.authz.permissions.ManageUsersPermission.class })
	public void removeUser(Long id) {
		try {
			User user = this.bs.exists(id, User.class);
			if (this.policy.isSelf(user) || !this.policy.canManage(user) || !this.policy.isMember(user)) {
				this.result.notFound();
				return;
			}
			if (sbs.isUserResponsibleForSomeLevel(id, this.domain.getCompany())) {
				this.success(false);
				return;
			}
			this.bs.removeFromCurrentCompany(user);
			this.success(true);
		} catch (Throwable ex) {
			LOGGER.error("Erro ao remover o usuário.", ex);
			this.fail("Não foi possível remover o usuário.");
		}
	}

	/**
	 * Bloqueia o acesso de um usuário à instituição atual.
	 */
	@Post("/api/user/{id}/block")
	@NoCache
	@Permissioned(value = AccessLevels.COMPANY_ADMIN, permissions = { ManageUsersPermission.class,
			org.forrisco.core.authz.permissions.ManageUsersPermission.class })
	public void blockUser(Long id) {
		this.setBlocked(id, true);
	}

	private void setBlocked(Long id, boolean blocked) {
		try {
			User user = this.bs.exists(id, User.class);
			if (this.policy.isSelf(user) || !this.policy.canManage(user) || !this.policy.isMember(user)) {
				this.result.notFound();
				return;
			}
			CompanyUser companyUser = this.bs.retrieveCompanyUser(user, this.domain.getCompany());
			companyUser.setBlocked(blocked);
			this.bs.persist(companyUser);
			this.success(companyUser);
		} catch (Throwable ex) {
			LOGGER.error("Erro ao alterar o bloqueio do usuário.", ex);
			this.fail("Não foi possível alterar o bloqueio do usuário.");
		}
	}

	/**
	 * Desbloqueia o acesso de um usuário à instituição atual.
	 */
	@Post("/api/user/{id}/unblock")
	@NoCache
	@Permissioned(value = AccessLevels.COMPANY_ADMIN, permissions = { ManageUsersPermission.class,
			org.forrisco.core.authz.permissions.ManageUsersPermission.class })
	public void unblockUser(Long id) {
		this.setBlocked(id, false);
	}

	/**
	 * Retorna o perfil de um usuário. Os dados pessoais só aparecem para o próprio
	 * usuário e para quem administra usuários na instituição.
	 */
	@Get("/api/user/profileUser/{id}")
	@NoCache
	@Permissioned
	@Consumes
	public void retrieveUserProfile(Long id) {
		try {
			User user = this.bs.exists(id, User.class);
			boolean self = this.policy.isSelf(user);
			if (!self && !this.policy.isMember(user)) {
				this.result.notFound();
				return;
			}
			if (!self && !this.canViewUsers()) {
				this.success(UserProfile.summary(user));
				return;
			}
			this.success(this.profileOf(user));
		} catch (Throwable ex) {
			LOGGER.error("Erro ao recuperar o perfil.", ex);
			this.fail("Não foi possível recuperar o perfil.");
		}
	}

	/**
	 * Upload da foto do usuário.
	 * 
	 * @param void.
	 * @return String Url que representa a foto do usuário.
	 */
	@Post("api/file/upload")
	@NoCache
	@Permissioned
	public void uploadFile() {
		try {
			this.success(new Controladora(this.request.getServletContext()).enviaArquivo(this.request));
		} catch (IllegalArgumentException | FileUploadException ex) {
			LOGGER.warn("Upload recusado.", ex);
			this.fail("O arquivo não foi aceito. Verifique o tipo e o tamanho.");
		} catch (Throwable ex) {
			LOGGER.error("Erro ao gravar o arquivo enviado.", ex);
			this.fail("Não foi possível gravar o arquivo.");
		}
	}

	/**
	 * Salva as permissões de usuários da instituição atual.
	 */
	@Post("/api/user/permissions")
	@NoCache
	@Permissioned(value = AccessLevels.COMPANY_ADMIN, permissions = { ManageUsersPermission.class,
			org.forrisco.core.authz.permissions.ManageUsersPermission.class })
	@Consumes
	public void saveUserPermissions(PaginatedList<UserPermission> permissions) {
		try {
			if (this.domain == null || permissions == null || permissions.getList() == null) {
				this.fail("Nenhuma permissão foi informada.");
				return;
			}
			// Confere tudo antes de gravar, para não aplicar só uma parte.
			List<UserPermission> changes = new ArrayList<UserPermission>();
			for (UserPermission permission : permissions.getList()) {
				User target = permission.getUser() == null ? null
						: this.bs.exists(permission.getUser().getId(), User.class);
				if (this.policy.isSelf(target) || !this.policy.canManage(target) || !this.policy.isMember(target)) {
					this.fail("Você não pode alterar as permissões deste usuário.");
					return;
				}
				permission.setUser(target);
				permission.setCompany(this.domain.getCompany());
				if (!this.bs.isPermissionChange(permission)) {
					continue;
				}
				if (!this.policy.canGrantPermission(permission.getPermission())) {
					this.fail("Você não pode conceder ou revogar esta permissão.");
					return;
				}
				changes.add(permission);
			}
			for (UserPermission permission : changes) {
				String url = this.domain.getBaseUrl() + "/#/users/profilerUser/" + permission.getUser().getId();
				this.bs.saveUserPermission(permission, url);
			}
			this.success();
		} catch (Throwable ex) {
			LOGGER.error("Erro ao salvar as permissões.", ex);
			this.fail("Não foi possível salvar as permissões.");
		}
	}

	/**
	 * Lista as permissões do próprio usuário ou, para quem administra usuários, de
	 * outro usuário da instituição.
	 */
	@Get("/api/user/permissions")
	@NoCache
	@Permissioned
	@Consumes
	public void listPermissions(Long userId) {
		try {
			User user = userId == null ? this.userSession.getUser() : this.bs.existsByUser(userId);
			if (!this.policy.isSelf(user) && !(this.policy.isMember(user) && this.canViewUsers())) {
				this.result.notFound();
				return;
			}
			this.success(this.bs.listPermissionsByUser(user));
		} catch (Throwable ex) {
			LOGGER.error("Erro ao listar as permissões.", ex);
			this.fail("Não foi possível listar as permissões.");
		}
	}

	/**
	 * Altera como o usuário recebe as notificações da instituição atual.
	 */
	@Post("/api/user/updateNotificationSettings")
	@NoCache
	@Permissioned
	@Consumes
	public void updateNotificationSettings(Long id, int notificationSetting) {
		if (this.domain == null) {
			this.fail("Você só pode atualizar configuração de notificação estando em um domínio de uma instituição.");
			return;
		}
		try {
			User user = this.bs.exists(id, User.class);
			boolean manager = this.userSession.getAccessLevel() >= AccessLevels.COMPANY_ADMIN.getLevel()
					&& this.policy.canManage(user);
			if (!this.policy.isMember(user) || !(this.policy.isSelf(user) || manager)) {
				this.result.notFound();
				return;
			}
			CompanyUser companyUser = this.bs.retrieveCompanyUser(user, this.domain.getCompany());
			companyUser.setNotificationSetting(notificationSetting);
			this.bs.persist(companyUser);
			this.success(companyUser);
		} catch (Throwable ex) {
			LOGGER.error("Erro ao atualizar as notificações.", ex);
			this.fail("Não foi possível atualizar as notificações.");
		}
	}

	
	/**
	 * Convida uma lista de usuários para a instituição atual.
	 */
	@Post("/api/user/importUsers")
	@Consumes
	@NoCache
	@Permissioned(value = AccessLevels.COMPANY_ADMIN, permissions = { ManageUsersPermission.class,
			org.forrisco.core.authz.permissions.ManageUsersPermission.class })
	public void importUsers(String nameList[], String emailList[], Integer accessList[]) {
		try {
			if (nameList == null || emailList == null || accessList == null || nameList.length != emailList.length
					|| nameList.length != accessList.length || nameList.length > MAX_IMPORTED_USERS) {
				this.fail("A lista de usuários é inválida ou tem mais de " + MAX_IMPORTED_USERS + " linhas.");
				return;
			}
			Map<String, Integer> lines = new LinkedHashMap<>(); // a linha de cada e-mail
			for (int i = 0; i < nameList.length; i++) {
				if (GeneralUtils.isEmpty(nameList[i]) || GeneralUtils.isEmpty(emailList[i])) {
					this.fail("O nome e o e-mail são obrigatórios em todas as linhas.");
					return;
				}
				Integer first = lines.putIfAbsent(AccessAttempts.simplify(emailList[i]), i);
				if (first != null && !UserBS.isSameEmail(emailList[first], emailList[i])) {
					this.fail("Os e-mails " + emailList[first] + " e " + emailList[i] + " são quase iguais. Confira os endereços.");
					return;
				}
				if (first != null && !Objects.equals(accessList[first], accessList[i])) {
					this.fail("O e-mail " + emailList[i] + " aparece com dois níveis de acesso. Deixe só um.");
					return;
				}
				if (!this.canAddUser(emailList[i], accessList[i])) {
					return;
				}
			}
			for (int i : lines.values()) { // um segundo convite invalidaria o link do primeiro
				this.bs.inviteUser(nameList[i], emailList[i], accessList[i]);
			}
			this.success();
		} catch (Throwable e) {
			LOGGER.error("Erro ao importar os usuários.", e);
			this.fail("Não foi possível importar os usuários.");
		}
	}

}
