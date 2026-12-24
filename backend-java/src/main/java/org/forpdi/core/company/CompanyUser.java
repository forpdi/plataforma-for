package org.forpdi.core.company;

import java.io.Serializable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;

import br.com.caelum.vraptor.serialization.SkipSerialization;
import org.forpdi.core.notification.NotificationSetting;;

/**
 * @author Renato R. R. de Oliveira
 * 
 */
@Entity(name = CompanyUser.TABLE)
@Table(name = CompanyUser.TABLE)
public class CompanyUser implements Serializable {
	public static final String TABLE = "fpdi_company_user";
	private static final long serialVersionUID = 1L;

	@Id
	@ManyToOne(targetEntity=Company.class, fetch=FetchType.EAGER, optional=false)
	private Company company;

	@Id
	@ManyToOne(targetEntity=User.class, fetch=FetchType.EAGER, optional=false)
	private User user;
	
	private boolean blocked = false;
	private int accessLevel = AccessLevels.AUTHENTICATED.getLevel();
	private int notificationSetting = NotificationSetting.DEFAULT.getSetting();	

	/**
	 * Falso enquanto quem já tinha conta em outra instituição não entra nesta. Até lá, os
	 * administradores daqui não veem nem alteram os dados da conta. Nulo nos vínculos antigos.
	 */
	@SkipSerialization
	@Column(nullable = true)
	private Boolean confirmed;

	public Company getCompany() {
		return company;
	}

	public void setCompany(Company company) {
		this.company = company;
	}

	public User getUser() {
		return user;
	}

	public void setUser(User user) {
		this.user = user;
	}

	public int getAccessLevel() {
		return accessLevel;
	}

	public void setAccessLevel(int accessLevel) {
		this.accessLevel = accessLevel;
	}

	public boolean isConfirmed() {
		return this.confirmed == null || this.confirmed;
	}

	public void setConfirmed(boolean confirmed) {
		this.confirmed = confirmed;
	}

	public boolean isBlocked() {
		return blocked;
	}

	public void setBlocked(boolean blocked) {
		this.blocked = blocked;
	}
	
	public int getNotificationSetting() {
		return notificationSetting;
	}

	public void setNotificationSetting(int notificationSetting) {
		this.notificationSetting = notificationSetting;
	}

	@Override
	public String toString() {
		return "CompanyUser [company=" + company.getName() + ", user=" + user.getName() + ", blocked=" + blocked + ", accessLevel="
				+ accessLevel + ", notificationSetting=" + notificationSetting + "]";
	}
	
	
}
