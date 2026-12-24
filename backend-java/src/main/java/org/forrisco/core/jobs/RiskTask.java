package org.forrisco.core.jobs;

import jakarta.enterprise.context.ApplicationScoped;

import org.forpdi.core.jobs.InspectionCaller;

import br.com.caelum.vraptor.tasks.Task;
import br.com.caelum.vraptor.tasks.scheduler.Scheduled;

/**
 * Tarefa que é executada a cada hora para verificar o estado dos riscos
 * 
 * @author Matheus Nascimento
 * 
 */
@ApplicationScoped
@Scheduled(fixedRate = 3600000, concurrent = false)
public class RiskTask implements Task {

	@Override
	public void execute() {
		InspectionCaller.call("api/risk/jobs/maturityInspection");
	}
}
