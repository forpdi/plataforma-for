package org.forpdi.system.factory;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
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
import org.hibernate.Session;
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
		Map<Long, Map<Long, List<Citation>>> users = this.archiveUsers();
		long unassigned = archives.stream().filter(archive -> !users.containsKey(archive.getId())).count();
		// Uma transação só: isto atrasa a inicialização, e pode haver milhares de anexos.
		this.dao.execute(session -> {
			for (Archive archive : archives) {
				archive.setOwnerSearched(true);
				this.assign(session, archive, users.getOrDefault(archive.getId(), Collections.emptyMap()));
				session.update(archive);
			}
		});
		if (unassigned > 0) {
			LOG.warnf("%s anexos antigos ficaram sem instituição, por não serem usados por nenhuma, e não serão entregues."
					+ " Defina company_id em fpdi_archive para liberá-los.", unassigned);
		}
	}

	/**
	 * Quem enviava um arquivo com o nome de outro já existente recebia o registro dele, mesmo de outra instituição.
	 * Um registro só pode ter uma dona: cada instituição fica com o seu, e continua abrindo o que já abria.
	 */
	private void assign(Session session, Archive archive, Map<Long, List<Citation>> companies) {
		Long first = companies.keySet().stream().min(Comparator.naturalOrder()).orElse(null);
		if (first == null) {
			return;
		}
		archive.setCompany(session.load(Company.class, first));
		companies.forEach((company, citations) -> {
			if (company.equals(first)) {
				return;
			}
			Archive copy = new Archive();
			copy.setName(archive.getName());
			copy.setStoredName(archive.getStoredName());
			copy.setDeleted(archive.isDeleted());
			copy.setOwnerSearched(true);
			copy.setCompany(session.load(Company.class, company));
			session.save(copy);
			citations.forEach(citation -> citation.moveTo(session, archive, copy));
		});
		if (companies.size() > 1) {
			LOG.warnf("O anexo %s (%s) era usado pelas instituições %s, porque a versão anterior entregava um arquivo já existente"
					+ " a quem enviasse outro com o mesmo nome. Cada uma ficou com o próprio registro: confira em cada instituição se"
					+ " o conteúdo é o dela e, se não for, envie o arquivo certo.", archive.getName(), archive.getId(), companies.keySet());
		}
	}

	/** Um registro que cita um anexo. */
	private static class Citation {
		private final Class<?> type;
		private final Long id;
		private final String link;

		Citation(Class<?> type, Long id, String link) {
			this.type = type;
			this.id = id;
			this.link = link;
		}

		void moveTo(Session session, Archive from, Archive to) {
			String suffix = "/file/" + from.getId();
			String newLink = this.link != null && this.link.endsWith(suffix)
					? this.link.substring(0, this.link.length() - suffix.length()) + "/file/" + to.getId() : this.link;
			session.createQuery("update " + this.type.getName() + " set fileLink = :link where id = :id")
					.setParameter("link", newLink).setParameter("id", this.id).executeUpdate();
			if (this.type == Process.class) {
				session.createQuery("update " + Process.class.getName() + " set file = :file where id = :id")
						.setParameter("file", to).setParameter("id", this.id).executeUpdate();
			}
		}
	}

	/** Os registros que citam cada anexo, em processos ou nos campos dos itens do ForRisco, por instituição. */
	private Map<Long, Map<Long, List<Citation>>> archiveUsers() {
		Map<Long, Map<Long, List<Citation>>> users = new HashMap<>();
		for (Object row : this.dao.newCriteria(Process.class).add(Restrictions.isNotNull("file")).setProjection(Projections.projectionList()
				.add(Projections.id()).add(Projections.property("fileLink")).add(Projections.property("company.id"))
				.add(Projections.property("file.id"))).list()) {
			Object[] columns = (Object[]) row;
			this.addUser(users, (Long) columns[3], (Long) columns[2], new Citation(Process.class, (Long) columns[0], (String) columns[1]));
		}
		this.addLinks(users, FieldItem.class, "item", "policy");
		this.addLinks(users, FieldSubItem.class, "subitem", "item", "policy");
		this.addLinks(users, PlanRiskItemField.class, "planRiskItem", "planRisk", "policy");
		this.addLinks(users, PlanRiskSubItemField.class, "planRiskSubItem", "planRiskItem", "planRisk", "policy");
		return users;
	}

	private void addLinks(Map<Long, Map<Long, List<Citation>>> users, Class<? extends Serializable> type, String... path) {
		Criteria criteria = this.dao.newCriteria(type).add(Restrictions.like("fileLink", "%/file/%"));
		String owner = null;
		for (String association : path) {
			criteria.createAlias(owner == null ? association : owner + "." + association, association);
			owner = association;
		}
		criteria.setProjection(Projections.projectionList().add(Projections.id()).add(Projections.property("fileLink"))
				.add(Projections.property(owner + ".company.id")));
		for (Object row : criteria.list()) {
			Object[] columns = (Object[]) row;
			Matcher link = ARCHIVE_LINK.matcher((String) columns[1]);
			if (link.find()) {
				this.addUser(users, Long.valueOf(link.group(1)), (Long) columns[2],
						new Citation(type, (Long) columns[0], (String) columns[1]));
			}
		}
	}

	private void addUser(Map<Long, Map<Long, List<Citation>>> users, Long archiveId, Long companyId, Citation citation) {
		if (companyId != null) {
			users.computeIfAbsent(archiveId, id -> new TreeMap<>()).computeIfAbsent(companyId, id -> new ArrayList<>()).add(citation);
		}
	}
}
