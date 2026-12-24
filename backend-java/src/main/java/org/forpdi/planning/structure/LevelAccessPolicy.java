package org.forpdi.planning.structure;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;

import org.forpdi.core.user.User;
import org.forpdi.core.user.UserBS;
import org.forpdi.core.user.auth.UserSession;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.core.user.authz.Permission;
import org.forpdi.planning.permissions.ManagePlanPermission;
import org.forpdi.planning.permissions.UpdateGoalPermission;

/**
 * Decide quem altera os níveis de um plano de metas. Os endpoints aceitam qualquer
 * colaborador porque ele pode ser o responsável pelo nível; é aqui que isso é conferido.
 */
@RequestScoped
public class LevelAccessPolicy {

	@Inject private UserSession session;
	@Inject private UserBS userBS;

	/** Gerencia todos os planos da instituição. */
	public boolean canManage() {
		return this.session.getAccessLevel() >= AccessLevels.MANAGER.getLevel()
				|| this.has(ManagePlanPermission.class);
	}

	/** Altera os planos de ação e os anexos do nível. */
	public boolean canContribute(StructureLevelInstance level) {
		return this.canManage() || this.isResponsible(level);
	}

	/** Edita os campos do nível. O responsável só edita metas. */
	public boolean canEdit(StructureLevelInstance level) {
		return this.canManage() || level.getLevel().isGoal() && this.isResponsible(level);
	}

	/** Informa o valor alcançado de uma meta. */
	public boolean canUpdateGoal(StructureLevelInstance goal) {
		return this.canEdit(goal) || this.has(UpdateGoalPermission.class);
	}

	private boolean isResponsible(StructureLevelInstance level) {
		User responsible = level == null ? null : this.userBS.retrieveResponsible(level);
		return responsible != null && this.session.getUser() != null
				&& responsible.getId().equals(this.session.getUser().getId());
	}

	private boolean has(Class<? extends Permission> permission) {
		return this.session.getPermissions().contains(permission.getCanonicalName());
	}
}
