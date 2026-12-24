package org.forpdi.core.jobs;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;

import javax.enterprise.context.ApplicationScoped;

import org.forpdi.core.properties.SystemConfigs;
import org.jboss.logging.Logger;

import br.com.caelum.vraptor.tasks.Task;
import br.com.caelum.vraptor.tasks.scheduler.Scheduled;

/**
 * Dispara as inspeções diárias. Os endpoints precisam do escopo de requisição,
 * por isso são chamados por HTTP, autenticados com a {@link InternalTaskKey}.
 */
@ApplicationScoped
@Scheduled(concurrent = false, cron = "0 0 13 * * ?")
public class DailyInspectionTask implements Task {

	private static final Logger LOG = Logger.getLogger(DailyInspectionTask.class);
	private static final int TIMEOUT_MS = 30 * 60 * 1000;
	private static final String[] ENDPOINTS = {
			"api/notification/jobs/goalsInspection",
			"api/notification/jobs/plansInspection",
			"api/notification/jobs/actionPlansInspection",
			"api/dashboard/jobs/indicatorHistory"
	};

	@Override
	public void execute() {
		String baseUrl = SystemConfigs.getConfig("sys.baseurl").replaceAll("/+$", "") + "/";
		for (String endpoint : ENDPOINTS) {
			try {
				int status = this.call(new URL(baseUrl + endpoint));
				if (status != HttpURLConnection.HTTP_OK) {
					LOG.errorf("A tarefa %s respondeu com o status %d.", endpoint, status);
				}
			} catch (IOException ex) {
				LOG.errorf(ex, "Falha ao executar a tarefa %s.", endpoint);
			}
		}
	}

	private int call(URL url) throws IOException {
		HttpURLConnection connection = (HttpURLConnection) url.openConnection();
		try {
			connection.setRequestMethod("POST");
			connection.setInstanceFollowRedirects(false);
			connection.setConnectTimeout(10000);
			connection.setReadTimeout(TIMEOUT_MS);
			connection.setRequestProperty(InternalTaskKey.HEADER, InternalTaskKey.value());
			connection.setDoOutput(true);
			connection.setFixedLengthStreamingMode(0);
			connection.getOutputStream().close();
			return connection.getResponseCode();
		} finally {
			connection.disconnect();
		}
	}
}
