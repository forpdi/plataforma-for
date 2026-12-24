package org.forpdi.core.user;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;

import org.forpdi.core.company.CompanyDomain;
import org.forpdi.core.company.CompanyUser;
import org.forpdi.core.event.Current;
import org.forpdi.core.user.auth.UserSession;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.core.user.authz.Permission;
import org.forpdi.core.user.authz.PermissionFactory;
import org.forpdi.core.user.authz.UserPermission;

/**
 * Decide o que o usuário autenticado pode fazer com a conta de outro usuário.
 * A conta vale para todas as instituições; o vínculo ({@link CompanyUser}) vale só
 * para uma. Quem administra uma instituição controla o vínculo com ela, mas só
 * altera a conta de quem não pertence a nenhuma outra.
 */
@RequestScoped
public class UserAccessPolicy {

	@Inject private UserSession session;
	@Inject private UserBS bs;
	@Inject @Current private CompanyDomain domain;

	public boolean isSystemAdmin() {
		return this.session.getAccessLevel() >= AccessLevels.SYSTEM_ADMIN.getLevel();
	}

	public boolean isSelf(User target) {
		return target != null && this.session.isLogged() && this.session.getUser().getId().equals(target.getId());
	}

	/** Ninguém concede um nível maior que o próprio. */
	public boolean canGrantLevel(int level) {
		if (level > this.session.getAccessLevel()) {
			return false;
		}
		for (AccessLevels known : AccessLevels.values()) {
			if (known.getLevel() == level) {
				return level > AccessLevels.NONE.getLevel();
			}
		}
		return false;
	}

	/** Só concede uma permissão quem a tem ou quem já alcança o nível que a dispensa. */
	public boolean canGrantPermission(String permissionId) {
		for (int i = 0; i < PermissionFactory.getInstance().size(); i++) {
			Permission permission = PermissionFactory.getInstance().get(i);
			if (permission.getId().equals(permissionId)) {
				return this.session.getAccessLevel() >= permission.getRequiredAccessLevel()
						|| this.session.getPermissions().contains(permissionId);
			}
		}
		return false;
	}

	/** Pertence à instituição atual e não tem nível maior que o de quem está autenticado. */
	public boolean canManage(User target) {
		if (target == null || target.isDeleted()) {
			return false;
		}
		if (this.isSystemAdmin()) {
			return true;
		}
		if (this.domain == null || target.getAccessLevel() >= AccessLevels.SYSTEM_ADMIN.getLevel()) {
			return false;
		}
		CompanyUser link = this.bs.retrieveCompanyUser(target, this.domain.getCompany());
		return link != null && link.getAccessLevel() <= this.session.getAccessLevel();
	}

	/**
	 * Dados pessoais e senha, que têm efeito em todas as instituições. Quem define a senha de
	 * uma conta pode entrar com ela, por isso não alcança quem tem permissões que ele não tem.
	 */
	public boolean canEditAccount(User target) {
		if (target == null || target.isDeleted()) {
			return false;
		}
		return this.isSelf(target) || this.isSystemAdmin() || (this.canManage(target)
				&& this.bs.isExclusiveAccount(target) && this.hasAllPermissionsOf(target));
	}

	/** A conta que também é de outra instituição, ou que a pessoa ainda não usou nesta, só mostra o básico. */
	public boolean canViewPersonalData(User target) {
		return this.isSelf(target) || this.isSystemAdmin()
				|| target.getAccessLevel() < AccessLevels.SYSTEM_ADMIN.getLevel() && this.bs.isExclusiveAccount(target);
	}

	private boolean hasAllPermissionsOf(User target) {
		for (UserPermission permission : this.bs.retrievePermissions(target)) {
			if (!this.canGrantPermission(permission.getPermission())) {
				return false;
			}
		}
		return true;
	}

	/** Pertence à instituição atual, sem considerar o nível. */
	public boolean isMember(User target) {
		return target != null && !target.isDeleted() && this.domain != null
				&& this.bs.retrieveCompanyUser(target, this.domain.getCompany()) != null;
	}
}
