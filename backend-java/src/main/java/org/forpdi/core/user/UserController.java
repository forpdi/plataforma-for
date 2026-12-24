package org.forpdi.core.user;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.forpdi.core.user.authz.PublicAccess;
import java.net.UnknownHostException;
import org.apache.commons.fileupload.FileUploadException;

import com.controladora.base.Controladora;
import javax.inject.Inject;
import javax.servlet.http.HttpServletRequest;
import javax.validation.constraints.NotNull;
import org.apache.commons.mail.EmailException;
import org.forpdi.core.abstractions.AbstractController;
import org.forpdi.core.bean.SessionInfo;
import org.forpdi.core.company.CompanyDomain;
import org.forpdi.core.company.CompanyUser;
import org.forpdi.core.event.Current;
import org.forpdi.core.notification.NotificationBS;
import org.forpdi.core.notification.NotificationSetting;
import org.forpdi.core.notification.NotificationType;
import org.forpdi.core.user.auth.PasswordHasher;
import org.forpdi.core.user.auth.PasswordPolicy;
import org.forpdi.core.user.auth.RateLimiter;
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
import org.forpdi.system.IndexController;
import org.hibernate.validator.constraints.NotEmpty;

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

	private static final long LOGIN_WINDOW = 15L * 60 * 1000;
	private static final long RECOVER_WINDOW = 60L * 60 * 1000;
	private static final int MAX_FAILURES_PER_ACCOUNT_AND_IP = 5;
	/** Maior que o limite por conta, porque uma instituição inteira pode sair pelo mesmo IP. */
	private static final int MAX_FAILURES_PER_IP = 100;
	/** Alto o bastante para que terceiros não bloqueiem a conta com facilidade. */
	private static final int MAX_FAILURES_PER_ACCOUNT = 50;
	private static final int MAX_IMPORTED_USERS = 500;
	private static final String ACCOUNT_DENIED =
			"Este usuário também pertence a outra instituição. Só ele pode alterar os próprios dados.";

	@Inject
	@Current
	private CompanyDomain domain;
	@Inject
	private UserBS bs;
	@Inject
	private UserAccessPolicy policy;
	@Inject
	private RateLimiter limiter;
	@Inject
	private StructureBS sbs;
	@Inject
	private UserSession userSession;
	@Inject
	private HttpServletRequest request;
	@Inject
	private NotificationBS notificationBS;

	/**
	 * Salvar um usuário
	 * 
	 * @param name
	 *            Nome do usuário.
	 * @param email
	 *            Email do usuário.
	 * @param accessLevel
	 *            Nível de acesso do usuário.
	 * @return User Usuário salvo
	 */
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
			if (!this.canAddUser(accessLevel)) {
				return;
			}
			this.success(this.bs.inviteUser(name, email, accessLevel));
		} catch (Throwable e) {
			LOGGER.error("Erro ao convidar o usuário.", e);
			this.fail("Não foi possível convidar o usuário.");
		}
	}

	private boolean canAddUser(Integer accessLevel) {
		if (this.domain == null) {
			this.fail("Você só pode cadastrar usuários estando em um domínio de uma instituição.");
			return false;
		}
		if (accessLevel == null || accessLevel >= AccessLevels.SYSTEM_ADMIN.getLevel()
				|| !this.policy.canGrantLevel(accessLevel)) {
			this.fail("Você não pode conceder este nível de acesso.");
			return false;
		}
		return true;
	}
	
	/**
	 * Cadastra um usuário sem enviar convite
	 * 
	 * @param name
	 *            Nome do usuário.
	 * @param email
	 *            Email do usuário.
	 * @param password
	 * 			  Senha do usuário.
	 * @param accessLevel
	 *            Nível de acesso do usuário.
	 * @return User Usuário cadastrado
	 */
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
			if (!this.canAddUser(accessLevel)) {
				return;
			}
			String passwordError = PasswordPolicy.validate(password);
			if (passwordError != null) {
				this.fail(passwordError);
				return;
			}
			this.success(this.bs.registerUser(name, email, password, accessLevel));
		} catch (Throwable e) {
			LOGGER.error("Erro ao cadastrar o usuário.", e);
			this.fail("Não foi possível cadastrar o usuário.");
		}
	}

	/**
	 * Atualizar um determinado campo do usuário.
	 * 
	 * @param id
	 *            Id do usuário que se deseja atualizar o campo.
	 * @param field
	 *            Campo que se deseja atualizar.
	 * @param value
	 *            Novo valor do campo.
	 * 
	 * @return void
	 */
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
				user.setBirthdate(GeneralUtils.parseDate(value));
			} else {
				this.fail("Campo inválido.");
				return;
			}
			this.bs.persist(user);
			this.success();
		} catch (Throwable e) {
			LOGGER.error("Erro ao atualizar o usuário.", e);
			this.fail("Não foi possível atualizar o usuário.");
		}
	}

	/**
	 * Reenviar convite para usuário acessar o sistema.
	 * 
	 * @param id
	 *            Id do usuário.
	 * @return Mensagem de feedback.
	 */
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
			this.bs.sendInvitationEmail(user);
			this.success("Convite reenviado com sucesso.");
		} catch (Throwable e) {
			LOGGER.error("Erro ao reenviar o convite.", e);
			this.fail("Não foi possível reenviar o convite.");
		}
	}

	/**
	 * Update em todos os campos do perfil do usuário.
	 * 
	 * @param user
	 *            Usuário que terá seus campos atualizados.
	 * @param passwordCurrent
	 *            Password atual do usuário.
	 * @param passwordNew
	 *            Novo passdoword do usuário.
	 * @param passwordNewTo
	 *            Confirmação do novo password.
	 * @return User Usuário com todos os campos do perfil atualizado.
	 */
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
			String error = this.duplicatedField(user, existent);
			if (error == null && changePassword) {
				if (this.bs.authenticate(existent.getEmail(), passwordCurrent) == null) {
					error = "Sua senha atual está incorreta";
				} else if (!passwordNew.equals(passwordNewTo)) {
					error = "Você deve inserir a mesma senha duas vezes para confirmá-la.";
				} else {
					error = PasswordPolicy.validate(passwordNew);
				}
			}
			if (error != null) {
				this.fail(error);
				return;
			}
			this.copyPersonalData(user, existent);
			existent.setEmail(user.getEmail());
			existent.setCpf(emptyToNull(user.getCpf()));
			this.bs.persist(existent);
			if (changePassword) {
				// Encerra as outras sessões e mantém a atual com um token novo.
				this.bs.changePassword(passwordNew, existent);
				this.userSession.login(this.bs.createToken(existent));
			}
			this.success(existent);
		} catch (Throwable e) {
			LOGGER.error("Erro ao atualizar o perfil.", e);
			this.fail("Não foi possível atualizar o perfil.");
		}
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
		if (this.belongsToAnother(this.bs.existsByEmail(data.getEmail()), owner)) {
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
	 * Usuário do tipo administrador realiza update em todos os campos de um
	 * usuário.
	 * 
	 * @param user
	 *            Usuário que terá seus campos atualizados.
	 * @param passwordNew
	 *            Novo password do usuário.
	 * @return User Usuário com todos os campos atualizados.
	 */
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
			int currentLevel = companyUser == null ? existent.getAccessLevel() : companyUser.getAccessLevel();
			boolean changeAccessLevel = currentLevel != user.getAccessLevel();
			boolean changePassword = passwordNew != null && !passwordNew.trim().isEmpty();
			boolean editAccount = this.policy.canEditAccount(existent);

			String error = this.duplicatedField(user, existent);
			if (error == null && changeAccessLevel
					&& (this.policy.isSelf(existent) || !this.policy.canGrantLevel(user.getAccessLevel()))) {
				error = "Você não pode conceder este nível de acesso.";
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
					existent.setEmail(user.getEmail());
					existent.setCpf(emptyToNull(user.getCpf()));
				}
				if (this.policy.isSystemAdmin()) {
					existent.setAccessLevel(user.getAccessLevel());
				}
				this.bs.persist(existent);
			}
			if (companyUser == null) {
				companyUser = new CompanyUser();
				companyUser.setUser(existent);
				companyUser.setCompany(this.domain.getCompany());
			}
			companyUser.setAccessLevel(user.getAccessLevel());
			this.bs.persist(companyUser);
			if (changePassword) {
				this.bs.changePassword(passwordNew, existent);
				if (this.policy.isSelf(existent)) {
					this.userSession.login(this.bs.createToken(existent));
				}
			}
			if (changeAccessLevel) {
				this.notifyAccessLevelChange(existent, companyUser);
			}
			this.success(existent);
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
	 * Atualizar a imagem de perfil do usuário.
	 * 
	 * @param user
	 *            Usuário que terá sua imagem de perfil atualizada.
	 * @param url
	 *            Url que contém a foto de perfil do usuário.
	 * @return User Usuário com a foto de perfil atualizada.
	 */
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
			this.success(existent);
		} catch (Throwable e) {
			LOGGER.error("Erro ao atualizar a foto.", e);
			this.fail("Não foi possível atualizar a foto.");
		}
	}

	/**
	 * Usuário do tipo administrador realiza update na foto de perfil de um
	 * usuário.
	 * 
	 * @param user
	 *            Usuário que terá a foto de perfil atualizada.
	 * @param url
	 *            Url que contém a foto do perfil do usuário.
	 */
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
	 * Realiza login do usuário.
	 * 
	 * @param email
	 *            Email do usuário.
	 * @param password
	 *            Password do usuário.
	 * @return SessionInfo Nova sessão com o usuário
	 */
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
			String ip = this.request.getRemoteAddr();
			String account = String.valueOf(email).trim().toLowerCase(Locale.ROOT);
			String accountFromIp = "login:" + ip + ":" + account;
			if (this.limiter.isExhausted(accountFromIp, MAX_FAILURES_PER_ACCOUNT_AND_IP)
					|| this.limiter.isExhausted("login-ip:" + ip, MAX_FAILURES_PER_IP)
					|| this.limiter.isExhausted("login-conta:" + account, MAX_FAILURES_PER_ACCOUNT)) {
				this.fail("Muitas tentativas de acesso. Aguarde alguns minutos e tente novamente.");
				return;
			}
			User user = this.bs.authenticate(email, password);
			if (user == null) {
				this.limiter.tryAcquire(accountFromIp, MAX_FAILURES_PER_ACCOUNT_AND_IP, LOGIN_WINDOW);
				this.limiter.tryAcquire("login-ip:" + ip, MAX_FAILURES_PER_IP, LOGIN_WINDOW);
				this.limiter.tryAcquire("login-conta:" + account, MAX_FAILURES_PER_ACCOUNT, LOGIN_WINDOW);
				this.fail("E-mail e/ou senha inválido(s).");
				return;
			}
			this.limiter.reset(accountFromIp);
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
			}
			this.userSession.login(this.bs.createToken(user));
			if (!this.userSession.isLogged()) {
				this.fail("Este usuário não tem acesso a esta instituição.");
				return;
			}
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
			this.fail("Ocorreu um erro inesperado: " + e.getMessage());
		}
	}

	/**
	 * Efetua logout do usuário.
	 * 
	 * @param void.
	 * @return void.
	 */
	@Get("/api/user/logout")
	@NoCache
	@PublicAccess
	public void logout() {
		try {
			this.userSession.logout();
			this.result.redirectTo(IndexController.class).index();
		} catch (Throwable e) {
			LOGGER.error("Unexpected runtime error", e);
			this.fail("Ocorreu um erro inesperado: " + e.getMessage());
		}
	}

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
	@Get("/api/user/session")
	@NoCache
	@PublicAccess
	public void fetchSession() {
		try {
			if (this.userSession.isLogged()) {
				this.success(new SessionInfo(this.userSession));
			} else {
				String auth = this.request.getHeader("Authorization");
				if (GeneralUtils.isEmpty(auth)) {
					this.fail("Not logged in.");
				} else {
					UserAccessToken token = this.bs.retrieveValidToken(SecureTokens.digest(auth));
					if (token == null) {
						this.fail("Invalid token.");
					} else {
						this.userSession.login(token);
						this.success(new SessionInfo(this.userSession));
					}
				}
			}
		} catch (Throwable e) {
			LOGGER.error("Unexpected runtime error", e);
			this.fail("Ocorreu um erro inesperado: " + e.getMessage());
		}
	}

	/**
	 * Recuperar password do usuário.
	 * 
	 * @param email
	 *            E-mail do usuário para recuperar a senha.
	 * @throws EmailException
	 * @throws UnknownHostException
	 */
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
			String account = String.valueOf(email).trim().toLowerCase(Locale.ROOT);
			boolean allowed = this.limiter.tryAcquire("recuperar-ip:" + this.request.getRemoteAddr(), 20, RECOVER_WINDOW)
					&& this.limiter.tryAcquire("recuperar-conta:" + account, 3, RECOVER_WINDOW);
			User user = allowed && this.domain != null ? this.bs.existsByEmail(email) : null;
			if (user != null && !user.isDeleted() && user.isActive()) {
				CompanyUser companyUser = this.bs.retrieveCompanyUser(user, this.domain.getCompany());
				if (companyUser != null && !companyUser.isBlocked()) {
					// O endereço vem do cadastro do domínio: o cabeçalho Host é controlado por quem faz o pedido.
					String url = this.domain.getBaseUrl().replaceAll("/+$", "") + "/#/reset-password/"
							+ this.bs.requestRecover(user).getRawToken();
					this.notificationBS.sendNotificationEmail(NotificationType.RECOVER_PASSWORD, url, "", user, null);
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
					existent.setName(user.getName());
					existent.setCpf(user.getCpf());
					existent.setCellphone(user.getCellphone());
					existent.setPhone(user.getPhone());
					existent.setDepartment(user.getDepartment());
					existent.setBirthdate(GeneralUtils.parseDate(birthdate));
					existent.setPassword(PasswordHasher.hash(user.getPassword()));
					existent.setActive(true);
					existent.setInviteToken(null);
					existent.setInviteExpiration(null);

					this.bs.persist(existent);
					this.notificationBS.sendNotificationEmail(NotificationType.WELCOME, "", "", existent, null);
					this.success(existent);
				} else {
					this.fail(msgError);
				}
			}
		} catch (Throwable ex) {
			LOGGER.errorf(ex, "Unexpected error occurred.");
			this.fail(ex.getMessage());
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
			if (user == null) {
				this.fail("Token de registro inválida.");
			} else {
				this.success();
			}
		} catch (Throwable ex) {
			LOGGER.errorf(ex, "Unexpected error occurred.");
			this.fail(ex.getMessage());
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
			if (passwordError != null) {
				this.fail(passwordError);
			} else if (this.bs.resetPassword(password, token)) {
				this.success();
			} else {
				this.fail("Token de recuperação inválida ou expirada.");
			}
		} catch (Throwable ex) {
			LOGGER.errorf(ex, "Unexpected error occurred.");
			this.fail(ex.getMessage());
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
			this.fail(ex.getMessage());
		}
	}

	/**
	 * Buscar usuário da instituição do domínio acessado.
	 * 
	 * @param id
	 *            Id do usuário.
	 * @return User usuário da instituição.
	 */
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
			CompanyUser companyUser = this.bs.retrieveCompanyUser(user, this.domain.getCompany());
			this.success(UserView.full(user, companyUser));
		} catch (Throwable ex) {
			LOGGER.error("Erro ao recuperar o usuário.", ex);
			this.fail("Não foi possível recuperar o usuário.");
		}
	}

	/**
	 * Buscar uma página com vários usuários de acordo com o número da página.
	 * 
	 * @param page
	 *            Número da página que se deseja recuperar os usuários.
	 * @return PaginatedList Lista dos usuários.
	 */
	/**
	 * Lista os usuários da instituição atual. Quem não administra usuários recebe
	 * apenas os dados necessários para escolher um responsável.
	 */
	@Get("/api/user")
	@NoCache
	@Permissioned
	public void listUsers(Integer page, Integer pageSize) {
		try {
			PaginatedList<User> users = this.bs.listFromCurrentCompany(page, pageSize);
			if (!this.canViewUsers()) {
				List<User> summaries = new ArrayList<User>(users.getList().size());
				for (User user : users.getList()) {
					summaries.add(UserView.summary(user));
				}
				users.setList(summaries);
			}
			this.success(users.getList(), users.getTotal());
		} catch (Throwable ex) {
			LOGGER.error("Erro ao listar os usuários.", ex);
			this.fail("Não foi possível listar os usuários.");
		}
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
	 * Deletar usuário.
	 * 
	 * @param id
	 *            Id do usuário que será deletado.
	 * @return boolean true - usuário deletado com sucesso. false - usuário não
	 *         deletado.
	 */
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
	 * Bloquear usuário.
	 * 
	 * @param id
	 *            Id do usuário que será bloquado.
	 * @return CompanyUser Instituição que o usuário está bloquado.
	 */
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
	 * Desbloquear usuário.
	 * 
	 * @param id
	 *            Id do usuário que será desbloqueado.
	 * @return companyUser Instituição que o usuário está desbloqueado.
	 */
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
	 * Buscar todos os campos do usuário.
	 * 
	 * @param id
	 *            Id do usuário para buscar todos os seus campos.
	 * @return User Usuário com todos os seus campos.
	 */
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
				this.success(UserView.summary(user));
				return;
			}
			CompanyUser companyUser = this.domain == null ? null
					: this.bs.retrieveCompanyUser(user, this.domain.getCompany());
			this.success(UserView.full(user, companyUser));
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
			LOGGER.warn("Upload recusado: " + ex.getMessage());
			this.fail("O arquivo não foi aceito. Verifique o tipo e o tamanho.");
		} catch (Throwable ex) {
			LOGGER.error("Erro ao gravar o arquivo enviado.", ex);
			this.fail("Não foi possível gravar o arquivo.");
		}
	}

	/**
	 * Salvar as permissões do usuário.
	 * 
	 * @param permissions
	 *            Lista com as permissões a serem salvas.
	 * @return UserPermission Lista de permissões do usuário.
	 */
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
	 * Listar as permições do sistema, se o usuário possuir essa permição local,
	 * o atributo "granted" vira como true
	 * 
	 * @param userId
	 *            id do usuário
	 * @return lista com as permições desse usuário
	 */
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
	 * Atualizar configuração de notificação.
	 * 
	 * @param id
	 *            Id do usuário que atualizará configurações de notificação.
	 * @param notificationSetting
	 *            Nova configuração de notificação.
	 * @return companyUser Instituição que o usuário está desbloqueado.
	 */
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
	 * Importar usuários.
	 * 
	 * @param nameList[]
	 *          Vetor de nomes.
	 * @param emailList[]
	 *            Vetor de emails.
	 * @param accessList[]
	 * 			Vetor de nível de acesso.	
	 */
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
			for (int i = 0; i < nameList.length; i++) {
				if (GeneralUtils.isEmpty(nameList[i]) || GeneralUtils.isEmpty(emailList[i])) {
					this.fail("O nome e o e-mail são obrigatórios em todas as linhas.");
					return;
				}
				if (!this.canAddUser(accessList[i])) {
					return;
				}
			}
			for (int i = 0; i < nameList.length; i++) {
				this.bs.inviteUser(nameList[i], emailList[i], accessList[i]);
			}
			this.success();
		} catch (Throwable e) {
			LOGGER.error("Erro ao importar os usuários.", e);
			this.fail("Não foi possível importar os usuários.");
		}
	}

}
