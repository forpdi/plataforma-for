package org.forpdi.system.factory;

import java.util.Objects;

import org.forpdi.planning.attribute.AttributeInstance;
import org.forpdi.planning.attribute.types.Percentage;
import org.hibernate.criterion.Restrictions;
import org.jboss.logging.Logger;

import br.com.caelum.vraptor.boilerplate.HibernateDAO;

/** Converte as porcentagens gravadas pelas versões anteriores. Pode ser executada de novo sem efeito. */
class LegacyPercentages {

	private static final Logger LOG = Logger.getLogger(LegacyPercentages.class);

	private final HibernateDAO dao;

	LegacyPercentages(HibernateDAO dao) {
		this.dao = dao;
	}

	void upgrade() {
		int upgraded = 0;
		for (AttributeInstance instance : this.dao.findByCriteria(this.dao.newCriteria(AttributeInstance.class)
				.createAlias("attribute", "attribute")
				.add(Restrictions.eq("attribute.type", Percentage.class.getCanonicalName()))
				.add(Restrictions.isNotNull("valueAsNumber")), AttributeInstance.class)) {
			Double number = Percentage.upgrade(instance.getAttribute().getType(), instance.getValue(), instance.getValueAsNumber());
			if (!Objects.equals(number, instance.getValueAsNumber())) {
				instance.setValueAsNumber(number);
				this.dao.persist(instance);
				upgraded++;
			}
		}
		if (upgraded > 0) {
			LOG.infof("%s porcentagens foram convertidas para o formato atual.", upgraded);
		}
	}
}
