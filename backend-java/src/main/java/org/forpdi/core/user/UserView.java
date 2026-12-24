package org.forpdi.core.user;

import org.forpdi.core.company.CompanyUser;

/**
 * Cópias do usuário para as respostas da API. Evita expor campos demais e alterar
 * por acidente a entidade gerenciada pelo Hibernate.
 */
public final class UserView {

	private UserView() {
	}

	/** Só o necessário para identificar um colega, sem dados pessoais. */
	public static User summary(User user) {
		User view = new User();
		view.setId(user.getId());
		view.setName(user.getName());
		view.setPicture(user.getPicture());
		view.setDepartment(user.getDepartment());
		view.setActive(user.isActive());
		view.setDeleted(user.isDeleted());
		view.setCreation(user.getCreation());
		return view;
	}

	/** Todos os dados, com o nível e o bloqueio válidos na instituição do vínculo. */
	public static User full(User user, CompanyUser companyUser) {
		User view = summary(user);
		view.setEmail(user.getEmail());
		view.setCpf(user.getCpf());
		view.setCellphone(user.getCellphone());
		view.setPhone(user.getPhone());
		view.setBirthdate(user.getBirthdate());
		view.setAccessLevel(user.getAccessLevel());
		if (companyUser != null) {
			view.setAccessLevel(Math.max(user.getAccessLevel(), companyUser.getAccessLevel()));
			view.setBlocked(companyUser.isBlocked());
			view.setNotificationSettings(companyUser.getNotificationSetting());
		}
		return view;
	}
}
