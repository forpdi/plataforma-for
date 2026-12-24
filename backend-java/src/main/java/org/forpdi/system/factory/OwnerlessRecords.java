package org.forpdi.system.factory;

import java.io.Serializable;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.forpdi.core.company.Company;
import org.forpdi.planning.plan.Plan;
import org.forpdi.planning.structure.Structure;
import org.forpdi.system.Archive;
import org.forrisco.core.item.FieldItem;
import org.forrisco.core.item.FieldSubItem;
import org.forrisco.core.item.PlanRiskItemField;
import org.forrisco.core.item.PlanRiskSubItemField;
import org.forrisco.core.process.Process;
import org.hibernate.Criteria;
import org.hibernate.criterion.Projections;
import org.hibernate.criterion.Restrictions;
import org.jboss.logging.Logger;

import br.com.caelum.vraptor.boilerplate.HibernateDAO;

/**
 * Define a instituição de processos, estruturas e anexos gravados por versões anteriores,
 * que aceitavam o campo vazio. Sem dono, processos e estruturas ficam visíveis a todas as
 * instituições e ninguém consegue alterá-los; anexos não são entregues a ninguém.
 */
class OwnerlessRecords {

	private static final Logger LOG = Logger.getLogger(OwnerlessRecords.class);

	private static final Pattern ARCHIVE_LINK = Pattern.compile("/file/(\\d{1,18})$");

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

	/**
	 * Cada anexo é examinado uma única vez: os vínculos criados depois da atualização não
	 * servem de prova, porque o link de um campo é texto livre.
	 */
	void assignArchives() {
		List<Archive> archives = this.dao.findByCriteria(this.dao.newCriteria(Archive.class)
				.add(Restrictions.isNull("company")).add(Restrictions.isNull("ownerSearched")), Archive.class);
		if (archives.isEmpty()) {
			return;
		}
		Map<Long, Set<Company>> users = this.archiveUsers();
		int unassigned = 0;
		for (Archive archive : archives) {
			Set<Company> companies = users.getOrDefault(archive.getId(), Collections.emptySet());
			if (companies.size() == 1) {
				archive.setCompany(companies.iterator().next());
			} else {
				unassigned++;
			}
			archive.setOwnerSearched(true);
		}
		// Uma transação só: isto atrasa a inicialização, e pode haver milhares de anexos.
		this.dao.execute(session -> archives.forEach(session::update));
		if (unassigned > 0) {
			LOG.warnf("%s anexos antigos ficaram sem instituição, por não serem usados por nenhuma ou por mais de"
					+ " uma, e não serão entregues. Defina company_id em fpdi_archive para liberá-los.", unassigned);
		}
	}

	/** Instituições que usam cada anexo, em processos ou nos campos dos itens do ForRisco. */
	private Map<Long, Set<Company>> archiveUsers() {
		Map<Long, Set<Company>> users = new HashMap<Long, Set<Company>>();
		for (Process process : this.dao.findByCriteria(
				this.dao.newCriteria(Process.class).add(Restrictions.isNotNull("file")), Process.class)) {
			this.addUser(users, process.getFile().getId(), process.getCompany());
		}
		this.addLinks(users, FieldItem.class, "item", "policy");
		this.addLinks(users, FieldSubItem.class, "subitem", "item", "policy");
		this.addLinks(users, PlanRiskItemField.class, "planRiskItem", "planRisk", "policy");
		this.addLinks(users, PlanRiskSubItemField.class, "planRiskSubItem", "planRiskItem", "planRisk", "policy");
		return users;
	}

	private void addLinks(Map<Long, Set<Company>> users, Class<? extends Serializable> type, String... path) {
		Criteria criteria = this.dao.newCriteria(type).add(Restrictions.like("fileLink", "%/file/%"));
		String owner = null;
		for (String association : path) {
			criteria.createAlias(owner == null ? association : owner + "." + association, association);
			owner = association;
		}
		criteria.setProjection(Projections.projectionList().add(Projections.property("fileLink"))
				.add(Projections.property(owner + ".company")));
		for (Object row : criteria.list()) {
			Matcher link = ARCHIVE_LINK.matcher((String) ((Object[]) row)[0]);
			if (link.find()) {
				this.addUser(users, Long.valueOf(link.group(1)), (Company) ((Object[]) row)[1]);
			}
		}
	}

	private void addUser(Map<Long, Set<Company>> users, Long archiveId, Company company) {
		if (company != null) {
			users.computeIfAbsent(archiveId, id -> new HashSet<Company>()).add(company);
		}
	}
}
