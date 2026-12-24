package org.forpdi.core.jobs;

import org.forpdi.core.user.authz.InternalTask;
import java.util.Calendar;
import java.util.Date;

import jakarta.inject.Inject;

import org.apache.commons.lang3.time.DateUtils;
import org.apache.commons.mail.EmailException;
import org.forpdi.core.abstractions.AbstractController;
import org.forpdi.core.company.CompanyDomain;
import org.forpdi.core.company.CompanyUser;
import org.forpdi.core.event.Current;
import org.forpdi.core.notification.NotificationBS;
import org.forpdi.core.notification.NotificationSetting;
import org.forpdi.core.notification.NotificationType;
import org.forpdi.core.user.User;
import org.forpdi.core.user.UserBS;
import org.forpdi.planning.attribute.AttributeInstance;
import org.forpdi.planning.fields.FieldsBS;
import org.forpdi.planning.fields.actionplan.ActionPlan;
import org.forpdi.planning.plan.Plan;
import org.forpdi.planning.plan.PlanBS;
import org.forpdi.planning.plan.PlanMacro;
import org.forpdi.planning.structure.StructureBS;
import org.forpdi.planning.structure.StructureLevelInstance;
import org.quartz.SchedulerException;

import br.com.caelum.vraptor.Controller;
import br.com.caelum.vraptor.Post;
import br.com.caelum.vraptor.boilerplate.bean.PaginatedList;

/**
 * Controller para eventos agendados de notificações.
 * 
 * @author Pedro Mutter
 * 
 * 
 *
 */
@Controller
public class ScheduledNotificationController extends AbstractController {

	@Inject
	private StructureBS sbs;
	@Inject
	private PlanBS pbs;
	@Inject
	private NotificationBS bs;
	@Inject
	private UserBS ubs;
	@Inject
	private FieldsBS fbs;
	@Inject
	@Current
	private CompanyDomain domain;

	/**
	 * Tarefa que verifica se as metas do sistema estão vencidas ou próximas a
	 * vencer, se sim é enviado uma notificação ao usuário, atraves do sistema e
	 * por e-mail.
	 * 
	 * @throws SchedulerException
	 */
	@Post(BASEPATH + "/notification/jobs/goalsInspection")
	@InternalTask
	public void inspectGoalsMaturity() throws SchedulerException {
		try {
			for (StructureLevelInstance goal : this.sbs.listGoals().getList()) {
				if (!goal.isClosed()) {
					this.inspect("a meta", goal.getId(), () -> this.inspectGoal(goal));
				}
			}
		} catch (Throwable ex) {
			LOGGER.error("Unexpected runtime error", ex);
		} finally {
			this.result.nothing();
		}
	}

	/**
	 * Tarefa que verifica se os planos de metas estão próximas a vencer, se
	 * sim, uma notificação é enviado aos usuários pertencentes à instituição do
	 * plano de meta.
	 * 
	 * @throws SchedulerException
	 */
	@Post(BASEPATH + "/notification/jobs/plansInspection")
	@InternalTask
	public void inspectPlansMaturity() throws SchedulerException {
		try {
			PaginatedList<PlanMacro> macros = this.pbs.listMacros(this.domain.getCompany(), false, null);
			for (PlanMacro macro : macros.getList()) {
				PaginatedList<Plan> plans = this.pbs.listPlans(macro, false, 0, null, null, 1);
				for (Plan plan : plans.getList()) {
					Calendar calendar = Calendar.getInstance();
					calendar.setTime(new Date());
					calendar.add(Calendar.DAY_OF_MONTH, 5);
					if (DateUtils.isSameDay(calendar.getTime(), plan.getEnd())) {
						String url = this.domain.getBaseUrl() + "/#/plan/" + plan.getParent().getId()
								+ "/details/subplan/" + plan.getId();
						this.bs.sendNotification(NotificationType.PLAN_CLOSE_TO_MATURITY, plan.getName(), "", null,
								url);
					}
				}
			}
		} catch (Throwable ex) {
			LOGGER.error("Unexpected runtime error", ex);
		} finally {
			this.result.nothing();
		}
	}

	/**
	 * Tarefa que verifica se os planos de ação estão próximas a vencer ou
	 * vencidos, se sim, uma notificação é enviado aos usuários pertencentes à
	 * instituição do plano de meta.
	 * 
	 * @throws SchedulerException
	 */
	@Post(BASEPATH + "/notification/jobs/actionPlansInspection")
	@InternalTask
	public void inspectActionPlanMaturity() throws SchedulerException {
		try {
			for (ActionPlan actionPlan : this.fbs.listActionPlans().getList()) {
				this.inspect("o plano de ação", actionPlan.getId(), () -> this.inspectActionPlan(actionPlan));
			}
		} catch (Throwable ex) {
			LOGGER.error("Unexpected runtime error", ex);
		} finally {
			this.result.nothing();
		}
	}

	private interface Inspection {
		void run() throws Exception;
	}

	/** Um registro com problema não pode impedir o aviso dos demais. */
	private void inspect(String what, Long id, Inspection inspection) {
		try {
			inspection.run();
		} catch (Exception ex) {
			LOGGER.errorf(ex, "Erro ao verificar o prazo: %s %s.", what, id);
		}
	}

	private void inspectGoal(StructureLevelInstance goal) throws EmailException {
		StructureLevelInstance parent = goal.getParent() == null ? null : this.sbs.retrieveLevelInstance(goal.getParent());
		if (parent == null || parent.isDeleted()) {
			return; // nas versões anteriores, o indicador podia ser excluído, e a meta não aparece mais nas telas
		}
		for (AttributeInstance attr : this.sbs.listAttributeInstanceByLevel(goal, false)) {
			NotificationType type = attr.getAttribute().isFinishDate()
					? this.typeFor(attr.getValueAsDate(), NotificationType.GOAL_CLOSE_TO_MATURITY, NotificationType.LATE_GOAL)
					: null;
			if (type == null) {
				continue;
			}
			User responsible = this.ubs.retrieveResponsible(goal);
			User parentResponsible = this.ubs.retrieveResponsible(parent);
			this.notify(type, goal.getName(), "", responsible, this.urlOf(goal));
			if (parentResponsible != null && (responsible == null || !responsible.getId().equals(parentResponsible.getId()))) {
				this.notify(type, goal.getName(), parent.getName(), parentResponsible, this.urlOf(goal));
			}
		}
	}

	private void inspectActionPlan(ActionPlan actionPlan) throws EmailException {
		if (actionPlan.isChecked()) {
			return;
		}
		StructureLevelInstance level = actionPlan.getLevelInstance();
		NotificationType type = this.typeFor(actionPlan.getEnd(), NotificationType.ACTION_PLAN_CLOSE_TO_MATURITY,
				NotificationType.LATE_ACTION_PLAN);
		if (type != null) {
			this.notify(type, actionPlan.getDescription(), level.getName(), this.ubs.retrieveResponsible(level), this.urlOf(level));
		}
	}

	/** O aviso devido hoje: cinco dias antes do prazo, ou todos os dias depois dele. */
	private NotificationType typeFor(Date end, NotificationType closeToMaturity, NotificationType late) {
		Date today = new Date();
		if (end == null) {
			return null;
		}
		return DateUtils.isSameDay(DateUtils.addDays(today, 5), end) ? closeToMaturity : today.after(end) ? late : null;
	}

	private String urlOf(StructureLevelInstance level) {
		return this.domain.getBaseUrl() + "/#/plan/" + level.getPlan().getParent().getId() + "/details/subplan/level/"
				+ level.getId();
	}

	/** Avisa a pessoa, se houver uma e ela ainda participar da instituição. */
	private void notify(NotificationType type, String text, String aux, User user, String url) throws EmailException {
		CompanyUser companyUser = user == null ? null : this.ubs.retrieveCompanyUser(user, this.domain.getCompany());
		if (companyUser == null) {
			return;
		}
		int setting = companyUser.getNotificationSetting();
		boolean byEmail = setting == NotificationSetting.DEFAULT.getSetting()
				|| setting == NotificationSetting.RECEIVE_ALL_BY_EMAIL.getSetting();
		if (byEmail || setting == NotificationSetting.DO_NOT_RECEIVE_EMAIL.getSetting()) {
			this.bs.sendNotification(type, text, aux, user.getId(), url);
		}
		if (byEmail) {
			this.bs.sendNotificationEmail(type, text, aux, user, url);
		}
	}
}
