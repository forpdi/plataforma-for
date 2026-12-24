package org.forrisco.core.process;



import jakarta.inject.Inject;

import org.forpdi.system.ArchiveBS;
import org.forpdi.core.abstractions.BusinessRuleException;
import java.io.Serializable;
import java.util.Arrays;
import java.util.LinkedList;
import java.util.Comparator;
import java.util.List;

import jakarta.enterprise.context.RequestScoped;

import org.forpdi.core.company.Company;
import org.forrisco.core.plan.PlanRisk;
import org.forrisco.core.process.ProcessUnit;
import org.forrisco.core.unit.Unit;
import org.forrisco.risk.Risk;
import org.forrisco.risk.objective.RiskActivity;
import org.forrisco.risk.objective.RiskProcess;
import org.hibernate.Criteria;
import org.hibernate.criterion.Projections;
import org.hibernate.criterion.Restrictions;

import br.com.caelum.vraptor.boilerplate.HibernateBusiness;
import br.com.caelum.vraptor.boilerplate.bean.PaginatedList;
import br.com.caelum.vraptor.boilerplate.util.GeneralUtils;


/**
 * @author Matheus Nascimento
 */
@RequestScoped
public class ProcessBS extends HibernateBusiness {

	@Inject private ArchiveBS archives;
	
	
	
	/**
	 * Salvar um novo processo
	 * 
	 * @param Process,
	 *			instância do processo
	 * @throws Exception 
	 *            
	 */
	public void save(Process process) throws Exception {
		process.setDeleted(false);
		
		if (GeneralUtils.isEmpty(process.getFileLink()) != (process.getFile() == null)) {
			throw new BusinessRuleException("Link do arquivo inconsistente");
		}
		this.persist(process);	
	}
	
	/**
	 * Salvar um novo processounit
	 * 
	 * @param ProcessUnit,
	 *			instância do processounit
	 *            
	 */
	public void save(ProcessUnit processunit) {
		processunit.setDeleted(false);
		this.persist(processunit);	
	}
	
	
	/**
	 * Recuperar process de uma unidade
	 * 
	 * @param Unit,
	 *            instância da unidade
	 *
	 */
	public PaginatedList<Process> listProcessByUnit(Unit unit) {
		
		PaginatedList<Process> results = new PaginatedList<Process>();
		List<Process> list = new LinkedList<Process>();
		
		Criteria criteria = this.dao.newCriteria(ProcessUnit.class)
				.add(Restrictions.eq("deleted", false))
				.add(Restrictions.eq("unit", unit));

		for(ProcessUnit processUnit : this.dao.findByCriteria(criteria, ProcessUnit.class)){
			Process process = processUnit.getProcess();
			List<Unit> relatedUnits = this.listRelatedUnits(process,unit.getPlanRisk());
			process.setRelatedUnits(relatedUnits);
			list.add(process);
		}
		results.setList(list);
		results.setTotal((long) list.size());
	 
		return results;
	}

	public PaginatedList<Process> listProcessByUnit(Unit unit, Integer page, Integer pageSize) {
		PaginatedList<Process> results = new PaginatedList<Process>();
		List<Process> list = new LinkedList<Process>();
		
		Criteria criteria = this.dao.newCriteria(ProcessUnit.class)
				.add(Restrictions.eq("deleted", false))
				.add(Restrictions.eq("unit", unit))
				.setFirstResult((page - 1) * pageSize)
				.setMaxResults(pageSize);

		Criteria count = this.dao.newCriteria(ProcessUnit.class)
				.add(Restrictions.eq("deleted", false))
				.add(Restrictions.eq("unit", unit))
				.setProjection(Projections.countDistinct("id"));
		
		for(ProcessUnit processUnit : this.dao.findByCriteria(criteria, ProcessUnit.class)){
			Process process = processUnit.getProcess();
			List<Unit> relatedUnits = this.listRelatedUnits(process,unit.getPlanRisk());
			process.setRelatedUnits(relatedUnits);
			list.add(process);
		}
		results.setList(list);
		results.setTotal((Long) count.uniqueResult());
	 
		return results;
	}

	public List<Unit> listRelatedUnits(Process process, PlanRisk planRisk) {
		List<Unit> units = new LinkedList<Unit>();
		Criteria criteria = this.dao.newCriteria(ProcessUnit.class)
				.createAlias("unit", "unit")
				.add(Restrictions.eq("deleted", false))
				.add(Restrictions.eq("process", process))
				.add(Restrictions.eq("unit.planRisk", planRisk));
			
		for (ProcessUnit processUnit : this.dao.findByCriteria(criteria, ProcessUnit.class)) {
			Unit unit = processUnit.getUnit();
			//unit.setUser(null);
			units.add(unit);
		}
		return units;
	}

	public List<ProcessUnit> getProcessUnitsByProcess(Process process) {
		Criteria criteria = this.dao.newCriteria(ProcessUnit.class)
			.add(Restrictions.eq("deleted", false))
			.add(Restrictions.eq("process", process));
		return this.dao.findByCriteria(criteria, ProcessUnit.class);
	}	
	
	/**
	 * Retorna todos os processo da instituição
	 * 
	 *@Param CompanyDomain instituição
	 *
	 * @return PaginatedList<Process>  lista de processos
	 */
	public PaginatedList<Process> listProcessByCompany(Company company) {
		
		Criteria criteria = this.dao.newCriteria(Process.class)
				.add(Restrictions.eq("deleted", false))
				.add(Restrictions.eq("company", company));

		Criteria count = this.dao.newCriteria(Process.class)
				.add(Restrictions.eq("deleted", false))
				.add(Restrictions.eq("company", company))
				.setProjection(Projections.countDistinct("id"));
		
		PaginatedList<Process> results = new PaginatedList<Process>();
		results.setList(this.dao.findByCriteria(criteria, Process.class));
		results.setTotal((Long) count.uniqueResult());
	 
		return results;
	}
	
	/**
	 * Retorna todos os processo do plano de risco
	 * 
	 * @Param PlanRisk plano
	 *
	 * @return PaginatedList<Process>  lista de processos
	 */
	public PaginatedList<Process> listProcessByPlan(PlanRisk planRisk) {
		
		Criteria criteria = this.dao.newCriteria(Process.class)
				.add(Restrictions.eq("deleted", false))
				.createAlias("unitCreator","unit")
				.add(Restrictions.eq("unit.planRisk",planRisk));

		Criteria count = this.dao.newCriteria(Process.class)
				.add(Restrictions.eq("deleted", false))
				.createAlias("unitCreator","unit")
				.add(Restrictions.eq("unit.planRisk",planRisk))
				.setProjection(Projections.countDistinct("id"));
		
		PaginatedList<Process> results = new PaginatedList<Process>();
		results.setList(this.dao.findByCriteria(criteria, Process.class));
		results.setTotal((Long) count.uniqueResult());
		
		return results;
	}


	
	

	/**
	 * Desfaz os vínculos de uma unidade que será excluída. Um processo criado por ela passa para
	 * outra unidade que o use, como a cópia dela em outro plano, e só é excluído se não houver nenhuma.
	 */
	public void removeUnit(Unit unit) {
		Criteria criteria = this.dao.newCriteria(ProcessUnit.class)
				.add(Restrictions.eq("deleted", false))
				.add(Restrictions.eq("unit", unit));
		for (ProcessUnit processUnit : this.dao.findByCriteria(criteria, ProcessUnit.class)) {
			Process process = processUnit.getProcess();
			processUnit.setDeleted(true);
			this.persist(processUnit);
			if (process.getUnitCreator() == null || !process.getUnitCreator().getId().equals(unit.getId())) {
				continue;
			}
			Unit heir = this.getProcessUnitsByProcess(process).stream().map(ProcessUnit::getUnit)
					.filter(other -> !other.isDeleted() && !other.getId().equals(unit.getId()))
					.min(Comparator.comparing((Unit other) -> !other.getPlanRisk().getId().equals(unit.getPlanRisk().getId())) // o mesmo plano primeiro
							.thenComparing(Unit::getId)).orElse(null);
			if (heir == null) {
				this.requireUnused(process);
				this.deleteProcess(process);
			} else {
				process.setUnitCreator(heir);
				this.persist(process);
			}
		}
	}

	/** O risco pode ser de uma unidade de outro plano, por isso a mensagem diz onde ele está. */
	private void requireUnused(Process process) {
		for (Class<? extends Serializable> link : Arrays.asList(RiskProcess.class, RiskActivity.class)) {
			Risk risk = (Risk) this.dao.newCriteria(link).add(Restrictions.eq("deleted", false)).add(Restrictions.eq("process", process))
					.setProjection(Projections.property("risk")).setMaxResults(1).uniqueResult();
			if (risk != null) {
				throw new BusinessRuleException(String.format("O processo \"%s\" é usado pelo risco \"%s\", da unidade \"%s\" (plano"
						+ " \"%s\"). Desvincule os dois antes de excluir.", process.getName(), risk.getName(), risk.getUnit().getName(),
						risk.getUnit().getPlanRisk().getName()));
			}
		}
	}

	/** Anota que o processo deixa de usar o anexo atual. */
	public void releaseFile(Process process) {
		if (process.getFile() != null) {
			this.archives.release(ArchiveBS.linkOf(process.getFile()));
		}
	}

	public void deleteProcess(Process process) {
		process.setDeleted(true);
		this.persist(process);
		this.releaseFile(process);
		List<ProcessUnit> processUnits = this.getProcessUnitsByProcess(process);
		for (ProcessUnit processUnit : processUnits) {
			processUnit.setDeleted(true);
			this.persist(processUnit);
		}
	}
}
