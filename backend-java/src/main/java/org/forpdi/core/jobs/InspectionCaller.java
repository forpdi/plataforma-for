package org.forpdi.core.jobs;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

import jakarta.enterprise.inject.spi.CDI;

import org.forpdi.core.company.CompanyDomain;
import org.forpdi.core.properties.SystemConfigs;
import org.hibernate.Criteria;
import org.hibernate.SessionFactory;
import org.hibernate.criterion.Projections;
import org.hibernate.criterion.Restrictions;
import org.jboss.logging.Logger;

import br.com.caelum.vraptor.boilerplate.HibernateDAO;
import br.com.caelum.vraptor.boilerplate.factory.SessionManager;

/**
 * Chama os endpoints marcados com `@InternalTask`, uma vez para cada instituição.
 * As tarefas agendadas rodam fora do escopo de requisição, do qual as regras de
 * negócio dependem; por isso a chamada é HTTP, autenticada com a {@link InternalTaskKey}.
 */
public final class InspectionCaller {

	private static final Logger LOG = Logger.getLogger(InspectionCaller.class);
	private static final int TIMEOUT_MS = 30 * 60 * 1000;

	private InspectionCaller() {
	}

	public static void call(String... endpoints) {
		// O endereço interno evita que a chave da tarefa saia do servidor.
		String baseUrl = SystemConfigs.getConfig("sys.internalurl", SystemConfigs.getConfig("sys.baseurl"))
				.replaceAll("/+$", "") + "/";
		for (Long domainId : listDomains()) {
			for (String endpoint : endpoints) {
				try {
					int status = post(new URL(baseUrl + endpoint), domainId);
					if (status != HttpURLConnection.HTTP_OK) {
						LOG.errorf("A tarefa %s respondeu com o status %d.", endpoint, status);
					}
				} catch (IOException ex) {
					LOG.errorf(ex, "Falha ao executar a tarefa %s.", endpoint);
				}
			}
		}
	}

	/** Um domínio por instituição, para não repetir as notificações. */
	private static List<Long> listDomains() {
		SessionManager manager = new SessionManager(CDI.current().select(SessionFactory.class).get());
		try {
			Criteria criteria = new HibernateDAO(manager).newCriteria(CompanyDomain.class)
					.createAlias("company", "company").add(Restrictions.eq("company.deleted", false))
					.setProjection(Projections.projectionList().add(Projections.groupProperty("company.id"))
							.add(Projections.min("id")));
			List<Long> domains = new ArrayList<Long>();
			for (Object row : criteria.list()) {
				domains.add((Long) ((Object[]) row)[1]);
			}
			return domains;
		} finally {
			manager.closeSession();
		}
	}

	private static int post(URL url, Long domainId) throws IOException {
		HttpURLConnection connection = (HttpURLConnection) url.openConnection();
		try {
			connection.setRequestMethod("POST");
			connection.setInstanceFollowRedirects(false);
			connection.setConnectTimeout(10000);
			connection.setReadTimeout(TIMEOUT_MS);
			connection.setRequestProperty(InternalTaskKey.HEADER, InternalTaskKey.value());
			connection.setRequestProperty(InternalTaskKey.DOMAIN_HEADER, domainId.toString());
			connection.setDoOutput(true);
			connection.setFixedLengthStreamingMode(0);
			connection.getOutputStream().close();
			return connection.getResponseCode();
		} finally {
			connection.disconnect();
		}
	}
}
