package org.forpdi.system.factory;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

import org.forpdi.planning.attribute.AggregateIndicator;
import org.forpdi.planning.fields.budget.Budget;
import org.forrisco.core.process.ProcessUnit;
import org.forrisco.risk.objective.RiskActivity;
import org.forrisco.risk.objective.RiskProcess;
import org.forrisco.risk.objective.RiskStrategy;
import org.hibernate.Criteria;
import org.hibernate.criterion.Projections;
import org.hibernate.criterion.Restrictions;
import org.jboss.logging.Logger;

import br.com.caelum.vraptor.boilerplate.HibernateDAO;

/**
 * As versões anteriores aceitavam, pela API, ligar um registro ao de outra instituição, o que as telas não ofereciam.
 * O isolamento recusa a leitura, e a tela inteira falha. O log diz o que desfazer: não dá para saber o que era certo.
 */
class CrossedLinks {

	private static final Logger LOG = Logger.getLogger(CrossedLinks.class);

	private final HibernateDAO dao;

	CrossedLinks(HibernateDAO dao) {
		this.dao = dao;
	}

	/** @return a tabela e o id de cada vínculo, inclusive os excluídos, que algumas telas também leem */
	List<String> report() {
		List<String> links = new ArrayList<>();
		this.find(links, RiskStrategy.class, RiskStrategy.TABLE, "risk.unit.planRisk.policy", "structure.plan.parent");
		this.find(links, RiskProcess.class, RiskProcess.TABLE, "risk.unit.planRisk.policy", "process");
		this.find(links, RiskActivity.class, RiskActivity.TABLE, "risk.unit.planRisk.policy", "process");
		this.find(links, ProcessUnit.class, ProcessUnit.TABLE, "unit.planRisk.policy", "process");
		this.find(links, Budget.class, Budget.TABLE, "levelInstance.plan.parent", "budgetElement");
		this.find(links, AggregateIndicator.class, AggregateIndicator.TABLE, "indicator.plan.parent", "aggregate.plan.parent");
		if (!links.isEmpty()) {
			LOG.warnf("%s vínculos ligam registros de instituições diferentes e impedem abrir as telas que os usam. Confira e"
					+ " exclua estas linhas do banco (tabela e id): %s", links.size(), links);
		}
		return links;
	}

	private void find(List<String> links, Class<? extends Serializable> type, String table, String owner, String other) {
		Criteria criteria = this.dao.newCriteria(type);
		String ownerAlias = join(criteria, "a", owner);
		String otherAlias = join(criteria, "b", other);
		criteria.add(Restrictions.neProperty(ownerAlias + ".company", otherAlias + ".company")).setProjection(Projections.id());
		for (Object id : criteria.list()) {
			links.add(table + " " + id);
		}
	}

	/** @return o apelido do último registro do caminho, que é o que tem a instituição */
	private static String join(Criteria criteria, String prefix, String path) {
		String alias = null;
		for (String association : path.split("\\.")) {
			String next = prefix + "_" + association;
			criteria.createAlias(alias == null ? association : alias + "." + association, next);
			alias = next;
		}
		return alias;
	}
}
