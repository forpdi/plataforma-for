package org.forpdi.core.user;

import java.util.Date;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;
import jakarta.persistence.Transient;

import org.forpdi.core.company.Company;
import org.forpdi.core.company.CompanyUser;
import org.forpdi.core.user.authz.AccessLevels;

import br.com.caelum.vraptor.boilerplate.SimpleLogicalDeletableEntity;
import br.com.caelum.vraptor.serialization.SkipSerialization;

/**
 * @author Renato R. R. de Oliveira
 * 
 */
@Entity(name = User.TABLE)
@Table(name = User.TABLE)
public class User extends SimpleLogicalDeletableEntity {
	public static final String TABLE = "fpdi_user";
	private static final long serialVersionUID = 1L;

	@Column(nullable=false, unique=true, length=255)
	@SkipSerialization
	private String email;

	@Column(nullable=true, unique=true, length=255)
	@SkipSerialization
	private String cpf;

	@Column(nullable=true, unique=true, length=255)
	@SkipSerialization
	private String cellphone;

	@Column(nullable=true, length=255)
	@SkipSerialization
	private String password;
	
	@Column(nullable=false, length=255)
	private String name;

	@Column(nullable=true, length=255)
	@SkipSerialization
	private String phone;

	@Column(nullable=true, length=255)
	private String department;
	
	@Column(nullable=true, length=255)
	private String picture;

	@Temporal(TemporalType.DATE)
	@Column(nullable=true)
	@SkipSerialization
	private Date birthdate;
	
	@Temporal(TemporalType.TIMESTAMP)
	@Column(nullable=false)
	private Date creation = new Date();
	
	/** Resumo do token de convite. O valor original só vai no e-mail. */
	@Column(nullable=true, length=128, unique=true)
	@SkipSerialization
	private String inviteToken;

	@Temporal(TemporalType.TIMESTAMP)
	@Column(nullable=true)
	@SkipSerialization
	private Date inviteExpiration;

	/** Valor de {@link #passwordCompany} quando a senha foi definida pela própria pessoa. */
	public static final long OWN_PASSWORD = 0;

	/**
	 * Instituição cujo administrador definiu a senha e portanto a conhece. Nulo só nas contas
	 * de versões anteriores que ainda não passaram pela inicialização.
	 */
	@Column(nullable=true)
	@SkipSerialization
	private Long passwordCompany = OWN_PASSWORD;

	/** A pessoa já abriu um link enviado a este e-mail. Sem isso, não há prova de que o endereço é dela. */
	@Column(nullable=true)
	@SkipSerialization
	private Boolean emailVerified;

	private boolean active = false;
	private int accessLevel = AccessLevels.NONE.getLevel();
	
	@Transient
	private boolean blocked = false;
	
	@Transient
	private int notificationSettings;
	
	public int getNotificationSettings() {
		return notificationSettings;
	}

	public void setNotificationSettings(int notificationSettings) {
		this.notificationSettings = notificationSettings;
	}

	public String getEmail() {
		return email;
	}

	public void setEmail(String email) {
		this.email = email;
	}

	public String getCpf() {
		return cpf;
	}

	public void setCpf(String cpf) {
		this.cpf = cpf;
	}

	public String getCellphone() {
		return cellphone;
	}

	public void setCellphone(String cellphone) {
		this.cellphone = cellphone;
	}

	public String getPassword() {
		return password;
	}

	public void setPassword(String password) {
		this.password = password;
	}

	public Long getPasswordCompany() {
		return passwordCompany;
	}

	public void setPasswordCompany(Long passwordCompany) {
		this.passwordCompany = passwordCompany;
	}

	public boolean isEmailVerified() {
		return Boolean.TRUE.equals(this.emailVerified);
	}

	public void setEmailVerified(boolean emailVerified) {
		this.emailVerified = emailVerified;
	}

	/** A senha definida pelo administrador de uma instituição não dá acesso às outras. */
	public boolean isPasswordValidIn(Company company) {
		return this.hasOwnPassword() || this.passwordCompany.equals(company.getId());
	}

	public boolean hasOwnPassword() {
		return this.passwordCompany == null || this.passwordCompany == OWN_PASSWORD;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getPhone() {
		return phone;
	}

	public void setPhone(String phone) {
		this.phone = phone;
	}

	public String getDepartment() {
		return department;
	}

	public void setDepartment(String department) {
		this.department = department;
	}
	
	public String getPicture() {
		return picture;
	}

	public void setPicture(String picture) {
		this.picture = picture;
	}

	public Date getBirthdate() {
		return birthdate;
	}

	public void setBirthdate(Date birthdate) {
		this.birthdate = birthdate;
	}

	public Date getCreation() {
		return creation;
	}

	public void setCreation(Date creation) {
		this.creation = creation;
	}

	public boolean isActive() {
		return active;
	}

	public void setActive(boolean active) {
		this.active = active;
	}

	/** Nível gravado no usuário. Só conta para o administrador do sistema: veja {@link #accessLevelIn}. */
	public int getAccessLevel() {
		return accessLevel;
	}

	/** Nível que vale na instituição do vínculo, que pode ser null. */
	public int accessLevelIn(CompanyUser link) {
		if (this.accessLevel >= AccessLevels.SYSTEM_ADMIN.getLevel()) {
			return AccessLevels.SYSTEM_ADMIN.getLevel();
		}
		return link == null ? AccessLevels.NONE.getLevel()
				: Math.min(link.getAccessLevel(), AccessLevels.COMPANY_ADMIN.getLevel());
	}

	public void setAccessLevel(int accessLevel) {
		this.accessLevel = accessLevel;
	}

	public String getInviteToken() {
		return inviteToken;
	}

	public void setInviteToken(String inviteToken) {
		this.inviteToken = inviteToken;
	}

	public Date getInviteExpiration() {
		return inviteExpiration;
	}

	public void setInviteExpiration(Date inviteExpiration) {
		this.inviteExpiration = inviteExpiration;
	}

	public boolean isBlocked() {
		return blocked;
	}

	public void setBlocked(boolean blocked) {
		this.blocked = blocked;
	}

	@Override
	public String toString() {
		return "User [id=" + this.getId() + "]";
	}

	
	
	
	
}
