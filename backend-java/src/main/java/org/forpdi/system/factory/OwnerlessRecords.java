package org.forpdi.system.factory;

import java.util.List;

import org.forpdi.core.company.Company;
import org.forpdi.planning.plan.Plan;
import org.forpdi.planning.structure.Structure;
import org.forrisco.core.process.Process;
import org.hibernate.criterion.Projections;
import org.hibernate.criterion.Restrictions;
import org.jboss.logging.Logger;

import br.com.caelum.vraptor.boilerplate.HibernateDAO;

/**
 * Define a instituição de processos e estruturas gravados por versões anteriores, que
 * aceitavam o campo vazio. Sem dono, o registro fica visível a todas as instituições e
 * ninguém consegue alterá-lo.
 */
class OwnerlessRecords {

	private static final Logger LOG = Logger.getLogger(OwnerlessRecords.class);

	private final HibernateDAO dao;

	OwnerlessRecords(HibernateDAO dao) {
		this.dao = dao;
	}

	void assignCompanies() {
		for (Process process : this.dao.findByCriteria(
				this.dao.newCriteria(Process.class).add(Restrictions.isNull("company")), Process.class)) {
			if (process.getUnitCreator() != null) {
				process.setCompany(process.getUnitCreator().getPlanRisk().getPolicy().getCompany());
				this.dao.persist(process);
			}
		}
		for (Structure structure : this.dao.findByCriteria(
				this.dao.newCriteria(Structure.class).add(Restrictions.isNull("company")), Structure.class)) {
			List<Company> companies = this.dao.findByCriteria(this.dao.newCriteria(Plan.class)
					.createAlias("parent", "macro").add(Restrictions.eq("structure", structure))
					.setProjection(Projections.distinct(Projections.property("macro.company"))), Company.class);
			if (companies.size() == 1) {
				structure.setCompany(companies.get(0));
				this.dao.persist(structure);
			} else {
				LOG.warnf("A estrutura %s (%s) não tem instituição definida e é usada por %s instituições.",
						structure.getId(), structure.getName(), companies.size());
			}
		}
	}
}
