package org.forpdi.core.jobs;

import jakarta.enterprise.context.ApplicationScoped;

import br.com.caelum.vraptor.tasks.Task;
import br.com.caelum.vraptor.tasks.scheduler.Scheduled;

/** Dispara as inspeções diárias. */
@ApplicationScoped
@Scheduled(concurrent = false, cron = "0 0 13 * * ?")
public class DailyInspectionTask implements Task {

	@Override
	public void execute() {
		InspectionCaller.call(
				"api/notification/jobs/goalsInspection",
				"api/notification/jobs/plansInspection",
				"api/notification/jobs/actionPlansInspection",
				"api/dashboard/jobs/indicatorHistory");
	}
}
