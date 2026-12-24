package org.forrisco.core.jobs;

import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.inject.Inject;

import org.apache.commons.mail.EmailException;
import org.forpdi.core.abstractions.AbstractController;
import org.forpdi.core.company.CompanyDomain;
import org.forpdi.core.event.Current;
import org.forpdi.core.notification.NotificationBS;
import org.forpdi.core.notification.NotificationType;
import org.forpdi.core.user.User;
import org.forpdi.core.user.UserBS;
import org.forpdi.core.user.authz.InternalTask;
import org.forrisco.risk.Risk;
import org.forrisco.risk.RiskBS;

import br.com.caelum.vraptor.Controller;
import br.com.caelum.vraptor.Post;

/** Inspeções agendadas do ForRisco, executadas uma vez para cada instituição. */
@Controller
public class ScheduledRiskController extends AbstractController {

	private static final long ONE_HOUR_MS = 60 * 60 * 1000;
	private static final int CLOSE_TO_MATURITY = 1;

	@Inject private RiskBS riskBS;
	@Inject private UserBS userBS;
	@Inject private NotificationBS notificationBS;
	@Inject @Current private CompanyDomain domain;

	/** Avisa os responsáveis e os administradores sobre riscos que ficaram próximos de vencer na última hora. */
	@Post(BASEPATH + "/risk/jobs/maturityInspection")
	@InternalTask
	public void inspectRisksMaturity() {
		try {
			for (Risk risk : this.riskBS.listRiskState(CLOSE_TO_MATURITY)) {
				long elapsed = System.currentTimeMillis() - this.riskBS.closeToMaturityDate(risk).getTime();
				if (elapsed > 0 && elapsed < ONE_HOUR_MS) {
					this.tryToNotifyMaturity(risk);
				}
			}
			this.success();
		} catch (Throwable ex) {
			LOGGER.error("Erro ao verificar o vencimento dos riscos.", ex);
			this.fail("Erro ao verificar o vencimento dos riscos.");
		}
	}

	/** O problema em um risco não pode impedir o aviso dos demais. */
	private void tryToNotifyMaturity(Risk risk) {
		try {
			this.notifyMaturity(risk);
		} catch (EmailException | RuntimeException ex) {
			LOGGER.errorf(ex, "Erro ao avisar sobre o vencimento do risco %s.", risk.getId());
		}
	}

	private void notifyMaturity(Risk risk) throws EmailException {
		String url = this.domain.getBaseUrl() + "/#/forrisco/plan-risk/" + risk.getUnit().getPlanRisk().getId()
				+ "/unit/" + risk.getUnit().getId() + "/risk/" + risk.getId() + "/monitor";
		Map<Long, User> recipients = new LinkedHashMap<>();
		recipients.put(risk.getUser().getId(), risk.getUser());
		recipients.put(risk.getUnit().getUser().getId(), risk.getUnit().getUser());
		for (User admin : this.userBS.listCompanyAdmins()) {
			recipients.put(admin.getId(), admin);
		}
		for (User recipient : recipients.values()) {
			this.notificationBS.sendNotificationEmail(NotificationType.FORRISCO_RISK_CLOSE_TO_MATURITY,
					risk.getName(), "aux", recipient, url);
		}
	}
}
