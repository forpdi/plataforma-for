package org.forpdi.system.factory;

import java.util.List;
import java.util.stream.Collectors;

import org.forpdi.planning.attribute.AggregateIndicator;
import org.hibernate.criterion.Restrictions;
import org.jboss.logging.Logger;

import br.com.caelum.vraptor.boilerplate.HibernateDAO;

/**
 * As cópias de PDIs feitas por versões anteriores têm indicadores agregados compostos pelos do original. A tela
 * também permite escolher os de outro PDI, então não dá para saber o que foi engano: o log só diz o que conferir.
 */
class BorrowedIndicators {

	private static final Logger LOG = Logger.getLogger(BorrowedIndicators.class);

	private final HibernateDAO dao;

	BorrowedIndicators(HibernateDAO dao) {
		this.dao = dao;
	}

	/** @return o endereço, no sistema, de cada indicador composto pelos de outro PDI */
	List<String> report() {
		List<String> borrowers = this.dao.findByCriteria(this.dao.newCriteria(AggregateIndicator.class)
				.createAlias("indicator", "indicator").createAlias("indicator.plan", "plan").createAlias("plan.parent", "macro")
				.createAlias("aggregate", "aggregate").createAlias("aggregate.plan", "source")
				.add(Restrictions.eq("deleted", false)).add(Restrictions.eq("indicator.deleted", false))
				.add(Restrictions.eq("indicator.aggregate", true)).add(Restrictions.eq("plan.deleted", false))
				.add(Restrictions.eq("macro.deleted", false)).add(Restrictions.neProperty("plan.parent", "source.parent")),
				AggregateIndicator.class).stream()
				.map(component -> String.format("#/plan/%s/details/subplan/level/%s",
						component.getIndicator().getPlan().getParent().getId(), component.getIndicator().getId()))
				.distinct().collect(Collectors.toList());
		if (!borrowers.isEmpty()) {
			LOG.warnf("%s indicadores agregados são compostos por indicadores de outro PDI. Se for uma cópia feita por uma"
					+ " versão anterior, refaça a composição com os indicadores da própria cópia: %s", borrowers.size(), borrowers);
		}
		return borrowers;
	}
}
