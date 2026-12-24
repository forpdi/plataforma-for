package org.forpdi.core.user;

import java.io.Serializable;
import java.util.Date;

import org.forpdi.core.company.CompanyUser;

/**
 * Dados de um usuário nas respostas da API. A entidade {@link User} aparece dentro
 * de muitos outros registros e por isso não inclui os dados pessoais no JSON; só
 * esta classe inclui, e apenas para quem pode vê-los.
 */
public class UserProfile implements Serializable {
	private static final long serialVersionUID = 1L;

	private Long id;
	private String name;
	private String picture;
	private String department;
	private boolean active;
	private boolean deleted;
	private Date creation;
	private int accessLevel;

	private String email;
	private String cpf;
	private String cellphone;
	private String phone;
	private Date birthdate;
	private boolean blocked;
	private int notificationSettings;

	private UserProfile() {
	}

	/** Só o necessário para identificar um colega, sem dados pessoais. */
	public static UserProfile summary(User user) {
		UserProfile profile = new UserProfile();
		profile.id = user.getId();
		profile.name = user.getName();
		profile.picture = user.getPicture();
		profile.department = user.getDepartment();
		profile.active = user.isActive();
		profile.deleted = user.isDeleted();
		profile.creation = user.getCreation();
		return profile;
	}

	/**
	 * Todos os dados, com o nível e o bloqueio válidos na instituição do vínculo.
	 * Use somente para o próprio usuário ou para quem administra usuários.
	 */
	public static UserProfile full(User user, CompanyUser companyUser) {
		UserProfile profile = summary(user);
		profile.email = user.getEmail();
		profile.cpf = user.getCpf();
		profile.cellphone = user.getCellphone();
		profile.phone = user.getPhone();
		profile.birthdate = user.getBirthdate();
		profile.accessLevel = user.getAccessLevel();
		if (companyUser != null) {
			profile.accessLevel = Math.max(user.getAccessLevel(), companyUser.getAccessLevel());
			profile.blocked = companyUser.isBlocked();
			profile.notificationSettings = companyUser.getNotificationSetting();
		}
		return profile;
	}

	public Long getId() {
		return id;
	}

	public String getName() {
		return name;
	}

	public String getEmail() {
		return email;
	}

	public int getAccessLevel() {
		return accessLevel;
	}
}
