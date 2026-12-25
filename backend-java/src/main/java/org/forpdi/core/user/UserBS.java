package org.forpdi.core.user;

import org.hibernate.type.TimestampType;
import org.forpdi.core.user.auth.PasswordPolicy;
import org.forpdi.core.abstractions.BusinessRuleException;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Date;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;

import org.apache.commons.mail.EmailException;
import org.forpdi.core.company.Company;
import org.forpdi.core.company.CompanyDomain;
import org.forpdi.core.company.CompanyUser;
import org.forpdi.core.event.Current;
import org.forpdi.core.notification.NotificationBS;
import org.forpdi.core.notification.NotificationSetting;
import org.forpdi.core.notification.NotificationType;
import org.forpdi.core.user.auth.PasswordHasher;
import org.forpdi.core.user.auth.SecureTokens;
import org.forpdi.core.user.auth.UserAccessToken;
import org.forpdi.core.user.auth.UserSession;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.core.user.authz.Permission;
import org.forpdi.core.user.authz.PermissionFactory;
import org.forpdi.core.user.authz.UserPermission;
import org.forpdi.core.utils.Consts;
import org.forpdi.planning.attribute.AttributeInstance;
import org.forpdi.planning.attribute.types.ResponsibleField;
import org.forpdi.planning.permissions.PermissionDTO;
import org.forpdi.planning.structure.StructureLevelInstance;
import org.hibernate.Criteria;
import org.hibernate.criterion.MatchMode;
import org.hibernate.criterion.Order;
import org.hibernate.criterion.Projections;
import org.hibernate.criterion.Restrictions;
import org.hibernate.sql.JoinType;

import br.com.caelum.vraptor.boilerplate.HibernateBusiness;
import br.com.caelum.vraptor.boilerplate.bean.PaginatedList;
import br.com.caelum.vraptor.boilerplate.util.GeneralUtils;

/**
 * @author Renato R. R. de Oliveira
 */
@RequestScoped
public class UserBS extends HibernateBusiness {

	private static final long KNOWN_ADDRESS_PERIOD = 30L * 24 * 60 * 60 * 1000;

	@Inject
	@Current
	private CompanyDomain domain;
	@Inject
	private NotificationBS notificationBS;

	private static final long INVITE_TTL = 7L * 24 * 60 * 60 * 1000;

	/**
	 * Salvar o usuário no banco de dados.
	 * 
	 * @param user
	 *            Usuário a ser salvo.
	 * @return void.
	 */
	public void save(User user) {
		if (this.existsByEmail(user.getEmail()) != null) {
			throw new BusinessRuleException("Já existe um usuários cadastrado com este e-mail.");
		}
		user.setPassword(PasswordHasher.hash(user.getPassword()));
		user.setActive(true);
		user.setDeleted(false);
		user.setCreation(new Date());
		this.persist(user);
	}

	/**
	 * Autenticar o usuário que está efetuando login.
	 * 
	 * @param email
	 *            E-mail do usuário.
	 * @param pwd
	 *            Passoword do usuário.
	 * @return User Usuário existe e tem acesso ao sistema.
	 */
	public User authenticate(String email, String pwd) {
		User user = GeneralUtils.isEmpty(email) ? null : this.existsByEmail(email);
		if (!PasswordHasher.matches(pwd, user == null || user.isDeleted() ? null : user.getPassword())) {
			return null;
		}
		if (PasswordHasher.needsRehash(user.getPassword())) {
			user.setPassword(PasswordHasher.hash(pwd));
			this.dao.persist(user);
		}
		return user;
	}

	/**
	 * Verifica se o usuário está deletado.
	 * 
	 * @param email
	 *            E-mail do usuário.
	 * @return boolean false Usuário está deletado. true Usuário não está
	 *         deletado.
	 */
	public boolean userIsDeleted(String email) {
		Criteria criteria = this.dao.newCriteria(User.class).add(Restrictions.eq("email", email))
				.add(Restrictions.eq("deleted", false));
		User user = (User) criteria.uniqueResult();
		if (user != null)
			return false;
		return true;
	}

	/**
	 * Cria um token de acesso para o usuário. Cada login tem o seu.
	 */
	public UserAccessToken createToken(User user) {
		// Os vencidos ficam por um tempo, porque dizem de quais endereços a pessoa costuma entrar.
		this.dao.execute(session -> session
				.createQuery("delete from " + UserAccessToken.TABLE + " where user = :user and expiration <= :now and creation <= :known")
				.setParameter("user", user).setParameter("now", new Date())
				.setParameter("known", new Date(System.currentTimeMillis() - KNOWN_ADDRESS_PERIOD)).executeUpdate());

		UserAccessToken token = new UserAccessToken();
		token.setUser(user);
		token.setCreation(new Date());
		token.setCreationIp(this.request.getRemoteAddr());
		token.setExpiration(new Date(token.getCreation().getTime() + token.getTtl()));
		token.setRawToken(SecureTokens.generate());
		this.dao.persist(token);
		return token;
	}

	/**
	 * Localiza um token de acesso pelo resumo gravado no banco.
	 * 
	 * @return o token, ou null se não existir, estiver vencido ou for de usuário excluído
	 */
	public UserAccessToken retrieveValidToken(String digest) {
		UserAccessToken token = this.dao.exists(digest, UserAccessToken.class);
		if (token == null || !token.getExpiration().after(new Date()) || token.getUser().isDeleted()) {
			return null;
		}
		return token;
	}

	/**
	 * Nas tabelas das versões anteriores, o MySQL arredonda a hora para o segundo mais próximo: a de agora poderia ficar
	 * no futuro, e a sessão continuaria aberta até ela chegar.
	 */
	private static Date justEnded() {
		return new Date(System.currentTimeMillis() - 1000);
	}

	/** Encerra uma sessão do usuário. O registro fica como histórico dos endereços usados pela pessoa. */
	public void revokeToken(String digest) {
		UserAccessToken token = this.dao.exists(digest, UserAccessToken.class);
		if (token != null && token.getExpiration().after(new Date())) {
			token.setExpiration(justEnded());
			this.dao.persist(token);
		}
	}

	/** Informa se a pessoa entrou deste IP, ou criou uma senha nele com o link do e-mail, nos últimos 30 dias. */
	public boolean hasRecentAccessFrom(User user, String ip) {
		return this.isRecent(UserAccessToken.class, "creation", "creationIp", user, ip)
				|| this.isRecent(UserRecoverRequest.class, "recover", "recoverIp", user, ip);
	}

	private boolean isRecent(Class<? extends Serializable> type, String date, String address, User user, String ip) {
		Date since = new Date(System.currentTimeMillis() - KNOWN_ADDRESS_PERIOD);
		Criteria criteria = this.dao.newCriteria(type)
				.add(Restrictions.eq("user", user)).add(Restrictions.eq(address, ip))
				.add(Restrictions.gt(date, since)).setProjection(Projections.rowCount());
		return (Long) criteria.uniqueResult() > 0;
	}

	/** Troca o e-mail e invalida os links de convite e de recuperação enviados para o anterior. */
	public void changeEmail(String email, User user) {
		boolean changed = !email.equalsIgnoreCase(user.getEmail());
		user.setEmail(email);
		if (changed) {
			user.setInviteToken(null);
			user.setEmailVerified(false);
		}
		this.dao.persist(user);
		if (changed) {
			this.dao.execute(session -> session
					.createQuery("update " + UserRecoverRequest.TABLE + " set used = true where user = :user")
					.setParameter("user", user).executeUpdate());
		}
	}

	/** Encerra todas as sessões do usuário e invalida os pedidos de recuperação de senha. */
	public void revokeAllTokens(User user) {
		this.dao.execute(session -> {
			session.createQuery("update " + UserAccessToken.TABLE + " set expiration = :ended where user = :user and expiration > :ended")
					.setParameter("user", user).setParameter("ended", justEnded()).executeUpdate();
			session.createQuery("update " + UserRecoverRequest.TABLE + " set used = true where user = :user")
					.setParameter("user", user).executeUpdate();
		});
	}

	/**
	 * Vincula um usuário à instituição atual e envia o convite, se ele ainda não
	 * tiver concluído o cadastro. A conta de quem já usa o sistema não é alterada.
	 */
	public User inviteUser(String name, String email, int accessLevel) throws EmailException {
		User user = this.existsByEmail(email);
		if (user == null) {
			user = new User();
			user.setEmail(email);
		} else if (user.isDeleted()) {
			this.resetAccount(user);
		}
		if (!user.isActive()) {
			user.setName(name);
			this.dao.persist(user);
		}
		this.linkToCurrentCompany(user, accessLevel);
		if (!user.isActive()) {
			this.sendInvitationEmail(user);
		}
		return user;
	}

	/**
	 * Cadastra um usuário já ativo. Se o e-mail pertencer a uma conta existente,
	 * apenas cria o vínculo, sem trocar a senha.
	 */
	public User registerUser(String name, String email, String password, int accessLevel, Long passwordCompany) {
		User user = this.existsByEmail(email);
		if (user != null && user.isDeleted()) {
			this.resetAccount(user);
		} else if (user != null) {
			this.linkToCurrentCompany(user, accessLevel);
			return user;
		} else {
			user = new User();
			user.setEmail(email);
		}
		user.setName(name);
		user.setPassword(PasswordHasher.hash(password));
		user.setPasswordCompany(passwordCompany);
		user.setActive(true);
		this.dao.persist(user);
		this.linkToCurrentCompany(user, accessLevel);
		return user;
	}

	/** Reaproveita o cadastro de um usuário excluído, sem manter o acesso anterior. */
	private void resetAccount(User user) {
		this.revokeAllTokens(user);
		this.clearPersonalData(user);
		user.setDeleted(false);
		user.setActive(false);
		user.setPassword(null);
		user.setPasswordCompany(User.OWN_PASSWORD);
		user.setEmailVerified(false);
		user.setAccessLevel(AccessLevels.NONE.getLevel());
	}

	/** Outra instituição pode reaproveitar a conta excluída e não deve herdar estes dados. */
	private void clearPersonalData(User user) {
		user.setCpf(null);
		user.setCellphone(null);
		user.setPhone(null);
		user.setBirthdate(null);
		user.setDepartment(null);
		user.setPicture(null);
	}

	/** Vincula o usuário à instituição atual, se ainda não participar dela. */
	public void linkToCurrentCompany(User user, int accessLevel) {
		if (this.retrieveCompanyUser(user, this.domain.getCompany()) != null) {
			return;
		}
		CompanyUser companyUser = new CompanyUser();
		companyUser.setCompany(this.domain.getCompany());
		companyUser.setUser(user);
		companyUser.setAccessLevel(accessLevel);
		companyUser.setConfirmed(this.countCompanies(user) == 0);
		this.dao.persist(companyUser);
	}

	/**
	 * Uma instituição vincula pelo e-mail uma conta que já existe, e qualquer pessoa pode trocar o
	 * próprio e-mail pelo de outra. Por isso, a conta só entra nela pela primeira vez depois de abrir
	 * um link enviado a esse e-mail, como o de recuperação de senha.
	 */
	public boolean hasProvedIdentity(CompanyUser companyUser) {
		User user = companyUser.getUser();
		return user.isPasswordValidIn(companyUser.getCompany())
				&& (companyUser.isConfirmed() || user.isEmailVerified());
	}

	/** Ao entrar na instituição que a vinculou, a pessoa aceita ser administrada por ela. */
	public void confirmCurrentCompany(User user) {
		CompanyUser companyUser = this.domain == null ? null
				: this.retrieveCompanyUser(user, this.domain.getCompany());
		if (companyUser != null && !companyUser.isConfirmed()) {
			companyUser.setConfirmed(true);
			this.dao.persist(companyUser);
		}
	}

	/** Remove o vínculo com a instituição atual. A conta só é excluída se não restar outro vínculo. */
	public void removeFromCurrentCompany(User user) {
		CompanyUser companyUser = this.retrieveCompanyUser(user, this.domain.getCompany());
		if (companyUser == null) {
			return;
		}
		this.dao.execute(session -> session
				.createQuery("delete from " + UserPermission.TABLE + " where user = :user and company = :company")
				.setParameter("user", user).setParameter("company", this.domain.getCompany()).executeUpdate());
		this.dao.delete(companyUser);
		if (this.countCompanies(user) == 0 && user.getAccessLevel() < AccessLevels.SYSTEM_ADMIN.getLevel()) {
			user.setDeleted(true);
			user.setInviteToken(null);
			this.clearPersonalData(user);
			this.dao.persist(user);
			this.revokeAllTokens(user);
		}
	}

	/** A conta só existe nesta instituição, e foi criada por ela ou a própria pessoa já entrou aqui. */
	public boolean isExclusiveAccount(User user) {
		CompanyUser link = this.domain == null ? null : this.retrieveCompanyUser(user, this.domain.getCompany());
		return link != null && link.isConfirmed() && this.countCompanies(user) == 1;
	}

	public long countCompanies(User user) {
		return (Long) this.dao.newCriteria(CompanyUser.class).add(Restrictions.eq("user", user))
				.setProjection(Projections.rowCount()).uniqueResult();
	}

	/**
	 * Envia e-mail para usuário que foi convidado.
	 * 
	 * @param User
	 *            Usuário que foi convidado.
	 * @throws EmailException
	 *             Exceção e-mail já está cadastrado no sistema.
	 */
	public void sendInvitationEmail(User user) throws EmailException {
		String token = SecureTokens.generate();
		this.saveInvitation(user, token);
		this.notificationBS.sendNotificationEmail(NotificationType.INVITE_USER, this.invitationUrl(token), "", user, null);
	}

	private void saveInvitation(User user, String token) {
		user.setInviteToken(SecureTokens.digest(token));
		user.setInviteExpiration(new Date(System.currentTimeMillis() + INVITE_TTL));
		this.dao.persist(user);
	}

	private String invitationUrl(String token) {
		return this.domain.getBaseUrl() + "#/register/" + token;
	}

	/**
	 * Busca usuário pelo e-mail.
	 * 
	 * @param email
	 *            E-mail para buscar o usuário.
	 * @return User Usuário que contém o e-mail.
	 */
	public User existsByEmail(String email) {
		User user = this.existsBySimilarEmail(email);
		return user != null && isSameEmail(user.getEmail(), email) ? user : null;
	}

	/** O equalsIgnoreCase igualaria letras de outros alfabetos, como o i sem pingo. */
	public static boolean isSameEmail(String one, String other) {
		return one.trim().toLowerCase(Locale.ROOT).equals(other.trim().toLowerCase(Locale.ROOT));
	}

	/**
	 * O MySQL ignora os acentos ao comparar, e o cadastro não aceita dois e-mails que só diferem por
	 * eles. São caixas postais diferentes: a conta de uma não serve para a outra.
	 */
	public User existsBySimilarEmail(String email) {
		return (User) this.dao.newCriteria(User.class).add(Restrictions.eq("email", email)).uniqueResult();
	}

	/**
	 * Busca usuário pelo cpf.
	 * 
	 * @param cpf
	 *            Cpf para buscar o usuário.
	 * @return User Usuário que contém o cpf.
	 */
	public User existsByCpf(String cpf) {
		Criteria criteria = this.dao.newCriteria(User.class).add(Restrictions.eq("cpf", cpf));
		return (User) criteria.uniqueResult();
	}

	/**
	 * Buscar usuário pelo celular.
	 * 
	 * @param cellphone
	 *            celular para buscar o usuário.
	 * @return User Usuário que contém o celular.
	 */
	public User existsByCellphone(String cellphone) {
		Criteria criteria = this.dao.newCriteria(User.class).add(Restrictions.eq("cellphone", cellphone));
		return (User) criteria.uniqueResult();
	}

	/**
	 * Busca um usuário pelo id, se ele participar da instituição atual. Os ids vêm
	 * de campos preenchidos livremente, como o responsável por uma meta.
	 * 
	 * @param idUser
	 *            Id do usuário para a busca.
	 * @return User Usuário encontrado, ou null.
	 */
	public User existsByUser(Long idUser) {
		User user = this.dao.exists(idUser, User.class);
		if (user == null || user.getAccessLevel() >= AccessLevels.SYSTEM_ADMIN.getLevel()) {
			return user;
		}
		boolean member = this.domain != null && this.retrieveCompanyUser(user, this.domain.getCompany()) != null;
		return member ? user : null;
	}

	/** Nome do usuário indicado em um campo de responsável, ou "-" se ele não for encontrado. */
	public String nameOf(String idUser) {
		User user = GeneralUtils.isEmpty(idUser) ? null : this.existsByUser(Long.valueOf(idUser));
		return user == null ? "-" : user.getName();
	}

	/**
	 * Buscar usuário pelo token de acesso.
	 * 
	 * @param token
	 *            token para buscar usuário.
	 * @return User Usuário que contém o token.
	 */
	public User existsByInviteToken(String token) {
		if (GeneralUtils.isEmpty(token)) {
			return null;
		}
		Criteria criteria = this.dao.newCriteria(User.class)
				.add(Restrictions.eq("inviteToken", SecureTokens.digest(token)))
				.add(Restrictions.gt("inviteExpiration", new Date())).add(Restrictions.eq("deleted", false));
		return (User) criteria.uniqueResult();
	}

	/**
	 * Os links dos convites das versões anteriores eram previsíveis. Quem abre um deles recebe outro, no e-mail convidado.
	 *
	 * @return a mensagem para a tela, ou null se o código não for de um convite antigo ainda pendente
	 */
	public String renewOldInvitation(String token) {
		if (GeneralUtils.isEmpty(token) || this.domain == null) {
			return null;
		}
		User user = (User) this.dao.newCriteria(User.class).add(Restrictions.eq("inviteToken", token))
				.add(Restrictions.isNull("inviteExpiration")).add(Restrictions.eq("active", false))
				.add(Restrictions.eq("deleted", false)).uniqueResult();
		CompanyUser link = user == null ? null : this.retrieveCompanyUser(user, this.domain.getCompany());
		if (link == null || link.isBlocked()) {
			return null;
		}
		String renewed = SecureTokens.generate();
		String digest = SecureTokens.digest(renewed);
		boolean first = this.replaceInvitation(user, token, digest, new Date(System.currentTimeMillis() + INVITE_TTL));
		try {
			if (first) { // de duas aberturas ao mesmo tempo, só uma envia
				this.notificationBS.sendInvitationNow(user, this.invitationUrl(renewed));
			}
		} catch (EmailException | RuntimeException ex) {
			// O código antigo volta a valer, para pedir outro quando o e-mail funcionar.
			this.replaceInvitation(user, digest, token, null);
			LOGGER.error("Não foi possível enviar o novo link de um convite antigo.", ex);
			return "Este convite é de uma versão anterior do sistema, e não foi possível enviar um novo link por e-mail. Peça ajuda a quem administra o sistema.";
		}
		return "Este convite é de uma versão anterior do sistema. Enviamos um novo link para o seu e-mail.";
	}

	/** @return false se o código já tiver sido trocado */
	boolean replaceInvitation(User user, String oldToken, String newToken, Date expiration) {
		int[] changed = new int[1];
		this.dao.execute(session -> changed[0] = session
				.createQuery("update " + User.class.getName() + " set inviteToken = :new, inviteExpiration = :expiration where id = :id and inviteToken = :old")
				.setParameter("new", newToken).setParameter("expiration", expiration, TimestampType.INSTANCE)
				.setParameter("id", user.getId()).setParameter("old", oldToken).executeUpdate());
		return changed[0] == 1;
	}

	/**
	 * Verificar se usuário é de uma determinada instituição.
	 * 
	 * @param user
	 *            Usuário para verificação.
	 * @param company
	 *            Instituição para verificação.
	 * @return CompanyUser Instituição que pertence a determinado usuário.
	 */
	public CompanyUser retrieveCompanyUser(User user, Company company) {
		Criteria criteria = this.dao.newCriteria(CompanyUser.class);
		criteria.add(Restrictions.eq("company", company));
		criteria.add(Restrictions.eq("user", user));
		return (CompanyUser) criteria.uniqueResult();
	}

	/**
	 * Busca Lista de permissões do usuário.
	 * 
	 * @param user
	 *            Usuário buscado para listar suas permissões.
	 * 
	 * @return List<UserPermission> Lista de permissões do usuário.
	 */
	public List<UserPermission> retrievePermissions(User user) {
		if (domain == null) {
			return new ArrayList<UserPermission>();
		}
		Criteria criteria = this.dao.newCriteria(UserPermission.class).add(Restrictions.eq("user", user))
				.add(Restrictions.eq("company", domain.getCompany())).add(Restrictions.eq("revoked", false));
		return this.dao.findByCriteria(criteria, UserPermission.class);
	}

	/**
	 * Recupera o nível de acesso do usuário para a company do domínio atual.
	 * 
	 * @param user
	 *            Usuário para recuperar o nível de acesso.
	 * @return Nível de acesso para a instituição atual.
	 */
	public int retrieveAccessLevel(User user) {
		if (user.isDeleted()) {
			return AccessLevels.NONE.getLevel();
		}
		CompanyUser companyUser = this.domain == null ? null
				: this.retrieveCompanyUser(user, this.domain.getCompany());
		boolean denied = companyUser == null || companyUser.isBlocked() || !this.hasProvedIdentity(companyUser);
		return user.accessLevelIn(denied ? null : companyUser);
	}

	/**
	 * Buscar página de usuários.
	 * 
	 * @param page
	 *            Número da página de usuários a ser buscada.
	 * @return PaginatedList<User> Página de usuários.
	 */
	public PaginatedList<User> list(int page) {
		PaginatedList<User> results = new PaginatedList<User>();
		Criteria criteria = this.dao.newCriteria(User.class).setFirstResult(page * 10).setMaxResults(10)
				.addOrder(Order.asc("name"));
		Criteria counting = this.dao.newCriteria(User.class).setProjection(Projections.countDistinct("id"));
		results.setList(this.dao.findByCriteria(criteria, User.class));
		results.setTotal((Long) counting.uniqueResult());
		return results;
	}

	/**
	 * Listar usuários da instituição do domínio acessado.
	 * 
	 * @param page
	 *            Número da página.
	 * 
	 * @return PaginatedList<User> Lista de usuários.
	 */
	public PaginatedList<UserProfile> listFromCurrentCompany(Integer page, Integer pageSize, UserSession administrator) {
		boolean personalData = administrator != null;

		if (page == null || page < 1) {
			page = 1;
		}
		if (pageSize == null) {
			pageSize = Consts.MIN_PAGE_SIZE;
		}
		PaginatedList<UserProfile> results = new PaginatedList<UserProfile>();
		if (this.domain == null) {
			Criteria criteria = this.dao.newCriteria(User.class).setFirstResult((page - 1) * pageSize)
					.setMaxResults(pageSize).addOrder(Order.asc("name"));
			Criteria counting = this.dao.newCriteria(User.class).setProjection(Projections.countDistinct("id"));
			List<UserProfile> users = new ArrayList<UserProfile>();
			for (User user : this.dao.findByCriteria(criteria, User.class)) {
				users.add(personalData ? UserProfile.full(user, null) : UserProfile.summary(user));
			}
			results.setList(users);
			results.setTotal((Long) counting.uniqueResult());

		} else {
			Criteria criteria = this.dao.newCriteria(CompanyUser.class)
					.setFirstResult((page - 1) * pageSize)
					.setMaxResults(pageSize)
					.add(Restrictions.eq("company", this.domain.getCompany()))
					.createAlias("user", "user", JoinType.INNER_JOIN)
					.addOrder(Order.asc("user.name"));
			
			Criteria counting = this.dao.newCriteria(CompanyUser.class)
					.add(Restrictions.eq("company", this.domain.getCompany()))
					.createAlias("user", "user", JoinType.INNER_JOIN)
					.setProjection(Projections.countDistinct("user.id"));
			
			List<CompanyUser> companyUsers = this.dao.findByCriteria(criteria, CompanyUser.class);
			List<UserProfile> users = new ArrayList<UserProfile>(companyUsers.size());
			Set<Long> restricted = personalData ? this.restrictedAccounts(companyUsers, administrator)
					: Collections.emptySet();
			for (CompanyUser companyUser : companyUsers) {
				User user = companyUser.getUser();
				if (!personalData) {
					users.add(UserProfile.summary(user));
				} else if (restricted.contains(user.getId())) {
					users.add(UserProfile.restricted(user, companyUser));
				} else {
					users.add(UserProfile.full(user, companyUser));
				}
			}
			results.setList(users);
			results.setTotal((Long) counting.uniqueResult());
		}
		return results;
	}

	/** A mesma regra de UserAccessPolicy.canViewPersonalData, com uma só consulta para a página inteira. */
	private Set<Long> restrictedAccounts(List<CompanyUser> companyUsers, UserSession administrator) {
		if (companyUsers.isEmpty() || administrator.getAccessLevel() >= AccessLevels.SYSTEM_ADMIN.getLevel()) {
			return Collections.emptySet();
		}
		List<User> users = new ArrayList<User>(companyUsers.size());
		Set<Long> restricted = new HashSet<Long>();
		for (CompanyUser companyUser : companyUsers) {
			users.add(companyUser.getUser());
			if (!companyUser.isConfirmed()
					|| companyUser.getUser().getAccessLevel() >= AccessLevels.SYSTEM_ADMIN.getLevel()) {
				restricted.add(companyUser.getUser().getId());
			}
		}
		restricted.addAll(this.dao.findByCriteria(this.dao.newCriteria(CompanyUser.class)
				.add(Restrictions.in("user", users)).add(Restrictions.ne("company", this.domain.getCompany()))
				.setProjection(Projections.property("user.id")), Long.class));
		restricted.remove(administrator.getUser().getId());
		return restricted;
	}

	/** Envia o link para a própria pessoa definir a senha. */
	public void sendRecoverEmail(User user) throws EmailException {
		// O endereço vem do cadastro do domínio: o cabeçalho Host é controlado por quem faz o pedido.
		String url = this.domain.getBaseUrl().replaceAll("/+$", "") + "/#/reset-password/"
				+ this.requestRecover(user).getRawToken();
		this.notificationBS.sendNotificationEmail(NotificationType.RECOVER_PASSWORD, url, "", user, null);
	}

	/**
	 * Requisição do usuário para recuperar a senha.
	 * 
	 * @param user
	 *            Usuário para recuperar a senha.
	 * @return UserRecoverRequest Requisição relizada.
	 */
	public UserRecoverRequest requestRecover(User user) {
		if (user == null)
			return null;
		UserRecoverRequest req = new UserRecoverRequest();
		req.setUser(user);
		req.setCreation(new Date());
		req.setCreationIp(this.request.getRemoteAddr());
		req.setExpiration(new Date(System.currentTimeMillis() + 1800000L));
		req.setRawToken(SecureTokens.generate());
		this.dao.persist(req);
		// TODO Send the recovering email.
		return req;
	}

	/** @return o código para criar uma senha, se esta for a que as versões anteriores davam ao administrador, ou null */
	public String requirePasswordChange(User user, String password) {
		boolean published = user.getAccessLevel() >= AccessLevels.SYSTEM_ADMIN.getLevel() && PasswordPolicy.PUBLISHED.equals(password);
		return published ? this.requestRecover(user).getRawToken() : null;
	}

	/**
	 * Trocar o password do usuário.
	 * 
	 * @param password
	 *            Novo password
	 * @param token
	 *            Token de identificação do usuário.
	 * @return boolean true Troca de password do usuário ocorreu com sucesso.
	 */
	public boolean resetPassword(String password, String token) {
		UserRecoverRequest req = this.retrieveRecoverRequest(token);
		if (req == null)
			return false;
		User user = req.getUser();
		user.setPassword(PasswordHasher.hash(password));
		user.setPasswordCompany(User.OWN_PASSWORD); // só quem recebe o e-mail chega aqui
		user.setEmailVerified(true);
		this.dao.persist(user);
		req.setRecover(new Date());
		req.setRecoverIp(this.request.getRemoteAddr());
		req.setUsed(true);
		this.dao.persist(req);
		this.revokeAllTokens(user);
		return true;
	}

	/**
	 * Trocar o password do usuário.
	 * 
	 * @param password
	 *            Novo password.
	 * @param user
	 *            Usuário para trocar seu password.
	 */
	public void changePassword(String password, User user) {
		// Não muda passwordCompany: o administrador que conhece a senha também pode trocá-la.
		user.setPassword(PasswordHasher.hash(password));
		this.dao.persist(user);
		this.revokeAllTokens(user);
	}

	/**
	 * Requisição para recuperar usuário.
	 * 
	 * @param token
	 *            Token de identificação do usuário a ser recuperado.
	 * @return UserRecoverRequest Requisição realizada.
	 * 
	 */
	public UserRecoverRequest retrieveRecoverRequest(String token) {
		if (GeneralUtils.isEmpty(token))
			return null;
		UserRecoverRequest req = this.dao.exists(SecureTokens.digest(token), UserRecoverRequest.class);
		if (req == null)
			return null;
		if (req.getExpiration().getTime() < System.currentTimeMillis())
			return null;
		if (req.isUsed() || req.getUser().isDeleted())
			return null;
		return req;
	}

	/**
	 * Listar usuários pela instituição.
	 * 
	 * @param void.
	 * @return PaginatedList<User> Lista contendo os usuários.
	 */
	public PaginatedList<User> listUsersByCompany() {
		PaginatedList<User> results = new PaginatedList<User>();
		Criteria criteria = this.dao.newCriteria(CompanyUser.class);

		criteria.createAlias("user", "user", JoinType.INNER_JOIN);
		criteria.add(Restrictions.eq("company", this.domain.getCompany()));
		criteria.add(Restrictions.eq("blocked", false));
		// criteria.add(Restrictions.eq("user.active",false));
		criteria.addOrder(Order.asc("user.name"));

		List<CompanyUser> companyUsers = this.dao.findByCriteria(criteria, CompanyUser.class);
		ArrayList<User> users = new ArrayList<User>(companyUsers.size());
		for (CompanyUser companyUser : companyUsers) {
			users.add(companyUser.getUser());
		}
		results.setList(users);
		return results;
	}

	/**
	 * Busca usuários da instituição atual pelo nome.
	 */
	public PaginatedList<User> listUsersBySearch(String terms) {
		PaginatedList<User> results = new PaginatedList<User>();
		List<User> users = new ArrayList<User>();
		if (this.domain != null) {
			Criteria criteria = this.dao.newCriteria(CompanyUser.class)
					.add(Restrictions.eq("company", this.domain.getCompany()))
					.createAlias("user", "user", JoinType.INNER_JOIN)
					.add(Restrictions.eq("user.deleted", false));
			if (!GeneralUtils.isEmpty(terms)) {
				criteria.add(Restrictions.ilike("user.name", terms, MatchMode.ANYWHERE));
			}
			for (CompanyUser companyUser : this.dao.findByCriteria(criteria, CompanyUser.class)) {
				users.add(companyUser.getUser());
			}
		}
		results.setList(users);
		results.setTotal((long) users.size());
		return results;
	}

	/**
	 * Listas as permissões do usuário.
	 * 
	 * @param user
	 *            Usuário que será listado suas permissões.
	 * @return PaginatedList<PermissionDTO> Lista de permissões do usuário.
	 */
	public PaginatedList<PermissionDTO> listPermissionsByUser(User user) {
		PaginatedList<PermissionDTO> results = new PaginatedList<PermissionDTO>();
		
		if(this.domain ==null || this.domain.getCompany() == null) {
			results.setTotal((long) 0);
			results.setList(new ArrayList<>());
			return results;
		}
		
		Criteria criteria = this.dao.newCriteria(UserPermission.class);
		criteria.setProjection(Projections.projectionList().add(Projections.property("permission"), "permission"));
		criteria.add(Restrictions.eq("user", user));
		criteria.add(Restrictions.eq("company", this.domain.getCompany()));
		criteria.add(Restrictions.eq("revoked", false));
		List<String> userPermissions = this.dao.findByCriteria(criteria, String.class);

		PermissionFactory factory = PermissionFactory.getInstance();
		List<PermissionDTO> dtoList = new ArrayList<>();
		factory.each(new Consumer<Permission>() {

			@Override
			public void accept(Permission t) {
				PermissionDTO dto = new PermissionDTO();
				dto.setPermission(t.getDisplayName());
				dto.setAccessLevel(t.getRequiredAccessLevel());
				dto.setDescription(t.getDescription());
				dto.setType(t.getClass().getCanonicalName());
				if (userPermissions.contains(t.getClass().getCanonicalName())) {
					dto.setGranted(true);
				} else {
					dto.setGranted(false);
				}
				dtoList.add(dto);
			}
		});

		results.setList(dtoList);
		results.setTotal((long) dtoList.size());
		return results;
	}

	/**
	 * Retornar as permissões do usuário pelo seu nível de acesso.
	 * 
	 * @param user
	 *            Usuário no qual será retornando suas permissões.
	 * @param permission
	 *            Nível de acesso do usuário.
	 * @return UserPermission Permissões do usuário.
	 */
	public UserPermission retrieveUserPermissionByUserAndPermission(User user, String permission) {
		Criteria criteria = this.dao.newCriteria(UserPermission.class);
		criteria.add(Restrictions.eq("user", user));
		criteria.add(Restrictions.eq("company", this.domain.getCompany()));
		criteria.add(Restrictions.eq("permission", permission));

		return (UserPermission) criteria.uniqueResult();
	}

	/** Indica se o pedido altera o que está gravado para o usuário. */
	public boolean isPermissionChange(UserPermission permission) {
		UserPermission existent = this.retrieveUserPermissionByUserAndPermission(permission.getUser(),
				permission.getPermission());
		boolean granted = existent != null && !existent.isRevoked();
		return granted == permission.isRevoked();
	}

	public void saveUserPermission(UserPermission permission, String url) throws EmailException {
		UserPermission existent = this.retrieveUserPermissionByUserAndPermission(permission.getUser(),
				permission.getPermission());
		if (existent == null) {
			existent = new UserPermission();
			existent.setCompany(permission.getCompany());
			existent.setPermission(permission.getPermission());
			existent.setUser(permission.getUser());
		}
		existent.setRevoked(permission.isRevoked());
		this.dao.persist(existent);

		if (permission.isRevoked()) {
			return;
		}
		CompanyUser companyUser = this.retrieveCompanyUser(permission.getUser(), this.domain.getCompany());
		int setting = companyUser.getNotificationSetting();
		boolean byEmail = setting == NotificationSetting.DEFAULT.getSetting()
				|| setting == NotificationSetting.RECEIVE_ALL_BY_EMAIL.getSetting();
		if (byEmail || setting == NotificationSetting.DO_NOT_RECEIVE_EMAIL.getSetting()) {
			this.notificationBS.sendNotification(NotificationType.PERMISSION_CHANGED,
					this.notificationBS.getPermissionText(permission), null, permission.getUser().getId(), url);
		}
		if (byEmail) {
			this.notificationBS.sendNotificationEmail(NotificationType.PERMISSION_CHANGED,
					this.notificationBS.getPermissionText(permission), "", permission.getUser(), url);
		}
	}

	/**
	 * Buscar responsável de um determinado nível do Plano de Metas.
	 * 
	 * @param levelInstance
	 *            Nível do Plano de Metas.
	 * @return User Responsável pelo nível do Plano de Metas.
	 */
	public User retrieveResponsible(StructureLevelInstance levelInstance) {
		Criteria criteria = this.dao.newCriteria(AttributeInstance.class);
		criteria.createAlias("attribute", "attribute");
		criteria.add(Restrictions.eq("levelInstance", levelInstance));
		criteria.add(Restrictions.eq("attribute.type", ResponsibleField.class.getCanonicalName()));
		criteria.addOrder(Order.asc("id")).setMaxResults(1); // uma estrutura própria pode ter mais de um campo desse tipo

		AttributeInstance instance = (AttributeInstance) criteria.uniqueResult();
		User user;
		if (instance != null && !GeneralUtils.isEmpty(instance.getValue())) {
			user = this.existsByUser(Long.valueOf(instance.getValue()));
		} else {
			user = null;
		}
		return user;
	}

	/** Lista os administradores da instituição atual que não estão bloqueados. */
	public List<User> listCompanyAdmins() {
		Criteria criteria = this.dao.newCriteria(CompanyUser.class)
				.add(Restrictions.eq("company", this.domain.getCompany())).add(Restrictions.eq("blocked", false))
				.add(Restrictions.eq("accessLevel", AccessLevels.COMPANY_ADMIN.getLevel()));
		List<User> admins = new ArrayList<User>();
		for (CompanyUser link : this.dao.findByCriteria(criteria, CompanyUser.class)) {
			if (!link.getUser().isDeleted()) {
				admins.add(link.getUser());
			}
		}
		return admins;
	}

}
