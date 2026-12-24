package org.forrisco.core.process;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import jakarta.inject.Inject;

import org.forpdi.core.notification.NotificationBS;
import org.forpdi.core.abstractions.AbstractController;
import org.forpdi.core.abstractions.BusinessRuleException;
import org.forpdi.core.company.CompanyDomain;
import org.forpdi.core.event.Current;
import org.forpdi.core.notification.NotificationType;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.core.user.authz.Permissioned;
import org.forpdi.core.utils.Consts;
import org.forpdi.system.Archive;
import org.forpdi.system.ArchiveBS;
import org.forrisco.core.plan.PlanRisk;
import org.forrisco.core.process.permissions.ManageProcessPermission;
import org.forrisco.core.unit.Unit;
import org.forrisco.risk.RiskBS;

import br.com.caelum.vraptor.Consumes;
import br.com.caelum.vraptor.Controller;
import br.com.caelum.vraptor.Delete;
import br.com.caelum.vraptor.Get;
import br.com.caelum.vraptor.Post;
import br.com.caelum.vraptor.Put;
import br.com.caelum.vraptor.boilerplate.NoCache;
import br.com.caelum.vraptor.boilerplate.bean.PaginatedList;

/**
 * @author Matheus Nascimento
 */
@Controller
public class ProcessController extends AbstractController{

	@Inject @Current private CompanyDomain domain;
	@Inject private ProcessBS processBS;
	@Inject private ArchiveBS archiveBS;
	@Inject private RiskBS riskBS;
	@Inject private NotificationBS notificationBS;
	
	protected static final String PATH =  BASEPATH +"/process";
	
	
	/**
	 * Salvar um processo em uma unidade.
	 * 
	 * @param Process
	 *            processo a ser salvo no banco de dados
	 * @return Process
	 */
	@Post( PATH + "/new")
	@Consumes
	@NoCache
	@Permissioned(value = AccessLevels.MANAGER, permissions = {ManageProcessPermission.class})
	public void saveProcess(Process process) {
		try {
 			Unit unit = this.processBS.exists(process.getUnit().getId(), Unit.class);
			if (unit == null) {
				this.fail("Unidade não encontrada.");
				return;
			}
			if(this.domain == null) {
				this.fail("Instituição não definida");
				return;
			}
			if (!this.resolveFile(process, null)) {
				return;
			}
			process.setCompany(this.domain.getCompany());
			process.setUnitCreator(unit);
			List<Unit> related = new ArrayList<>();
			this.transactions.run(() -> {
				this.holdPlans(unit.getPlanRisk(), process.getRelatedUnits());
				this.transactions.hold(unit);
				this.processBS.save(process);
				this.link(process, unit);
				if (process.getRelatedUnits() != null) {
					for (Unit relatedUnit : this.activeUnits(process.getRelatedUnits())) {
						this.link(process, relatedUnit);
						related.add(relatedUnit);
					}
				}
			});
			for (Unit relatedUnit : related) {
				this.sendMail(relatedUnit, unit, relatedUnit.getUser(), process);
			}

			this.success(process);
		} catch (Throwable ex) {
			LOGGER.error("Unexpected runtime error", ex);
			this.fail(ex);
		}
	}

	/**
	 * As unidades pedidas que ainda existem, protegidas contra a exclusão até o fim da operação. A lista da
	 * tela pode estar desatualizada, e os dados da unidade e do responsável vêm sempre do banco.
	 */
	private List<Unit> activeUnits(List<Unit> requested) {
		List<Unit> units = new ArrayList<>();
		for (Unit reference : requested) {
			Unit unit = this.processBS.exists(reference.getId(), Unit.class);
			if (unit != null && !unit.isDeleted()) {
				units.add(unit);
			}
		}
		units.sort(Comparator.comparing(Unit::getId)); // sempre na mesma ordem, para que ninguém espere em círculo
		units.forEach(this.transactions::hold);
		return units;
	}

	/**
	 * Protege o plano do processo e os das unidades ligadas a ele, antes de qualquer unidade e sempre na mesma
	 * ordem. Quem exclui um plano começa por ele: duas pessoas nunca esperam uma pela outra.
	 */
	private void holdPlans(PlanRisk own, List<Unit> units) {
		Map<Long, PlanRisk> plans = new TreeMap<>();
		if (units != null) {
			for (Unit reference : units) {
				Unit unit = this.processBS.exists(reference.getId(), Unit.class);
				if (unit != null && !unit.isDeleted() && !unit.getPlanRisk().isDeleted()) {
					plans.put(unit.getPlanRisk().getId(), unit.getPlanRisk());
				}
			}
		}
		if (own != null) {
			plans.put(own.getId(), own);
		}
		plans.values().forEach(this.transactions::hold);
	}

	private List<Unit> linkedUnits(Process process) {
		List<Unit> units = new ArrayList<>();
		this.processBS.getProcessUnitsByProcess(process).forEach(processUnit -> units.add(processUnit.getUnit()));
		return units;
	}

	/** O plano da unidade que criou o processo: excluí-lo ou excluir a unidade também exclui o processo. */
	private static PlanRisk planOf(Process process) {
		return process.getUnitCreator() == null ? null : process.getUnitCreator().getPlanRisk();
	}

	private void link(Process process, Unit unit) {
		ProcessUnit processUnit = new ProcessUnit();
		processUnit.setProcess(process);
		processUnit.setUnit(unit);
		this.processBS.save(processUnit);
	}
	
	/**
	 * Retorna Processos de uma unidade.
	 * 
	 * @param Unit
	 *            Id da unidade.
	 * @return <PaginatedList> Process
	 */
	@Get( PATH + "/{id}")
	@NoCache
	@Permissioned
	public void listProcesses(Long id, Integer page, Integer pageSize) {
		try {
			Unit unit = this.processBS.exists(id, Unit.class);
			if (page == null || page < 1) {
				page = 1;
			}
			if (pageSize == null) {
				pageSize = Consts.MED_PAGE_SIZE;
			}
			PaginatedList<Process> process = this.processBS.listProcessByUnit(unit, page, pageSize);
			this.success(process);
		} catch (Throwable ex) {
			LOGGER.error("Unexpected runtime error", ex);
			this.fail(ex);
		}
	}
	
	
	
	
	/**
	 * Retorna processos do Plano de Risco.
	 * 
	 * 
	 * @param Long 
	 * 			id	do plano de risco
	 * 
	 * @return PaginatedList<RiskProcess>
	 * 			Lista de Processos 
	 */
	@Get(PATH + "/allByPlan")
	@NoCache
	@Permissioned
	public void listProcess(Long planId) {
		try {
			
			PlanRisk planRisk = this.processBS.exists(planId, PlanRisk.class);
			if (planRisk == null || planRisk.isDeleted()) {
				this.fail("Plano de Risco não encotrado");
				return;
			}
			
			PaginatedList<Process> list= this.processBS.listProcessByPlan(planRisk);
			
			this.success(list);
		} catch (Throwable ex) {
			LOGGER.error("Unexpected runtime error", ex);
			this.fail(ex);
		}
	}
	
	
	

	/**
	 * Deleta um processos
	 * 
	 * @param id
	 *            Id do processo
	 */
	@Delete( PATH + "/{id}")
	@NoCache
	@Permissioned(value = AccessLevels.MANAGER, permissions = {ManageProcessPermission.class})
	public void deleteProcesses(Long id) {
		try {
			Process process = this.processBS.exists(id, Process.class);
			if (process == null) {
				this.fail("Processo não encontrado.");
				return;
			}
			
			this.transactions.run(() -> {
				this.holdPlans(planOf(process), this.linkedUnits(process));
				this.transactions.hold(process);
				if (this.riskBS.hasLinkedRiskProcess(process) || this.riskBS.hasLinkedRiskActivity(process)) {
					throw new BusinessRuleException("Processo vinculado a um Risco. É necessário deletar a vinculação no Risco"
							+ " para depois excluir o processo.");
				}
				this.processBS.deleteProcess(process);
			});
			this.archiveBS.deleteReleased();
				
			this.success();

		} catch (Throwable ex) {
			LOGGER.error("Unexpected runtime error", ex);
			this.fail(ex);
		}
	}	

	/**
	 * Alterar um processo
	 * 
	 * @param Process
	 *            processo a ser alterado no banco de dados
	 */
	@Put(PATH)
	@Consumes
	@NoCache
	@Permissioned(value = AccessLevels.MANAGER, permissions = {ManageProcessPermission.class})
	public void updateProcess(Process process) {
		try {
			Process existent = this.processBS.exists(process.getId(), Process.class);
			if (existent == null) {
				this.fail("Processo não encontrado.");
				return;
			}
			if (!this.resolveFile(process, existent.getFile())) {
				return;
			}
			List<Unit> notifiedUnits = new LinkedList<>();
			this.transactions.run(() -> {
				List<Unit> units = this.linkedUnits(existent);
				units.addAll(process.getRelatedUnits());
				this.holdPlans(planOf(existent), units);
				this.transactions.hold(existent);
				List<ProcessUnit> processUnitsExistent = this.processBS.getProcessUnitsByProcess(process);
				List<Unit> relatedUnits = process.getRelatedUnits();
				List<ProcessUnit> newProcessUnits = new LinkedList<>();

				// mapeia todos os processUnits
				Map<Long, ProcessUnit> processUnitsExistentMap = new HashMap<>();
				for (ProcessUnit processUnit : processUnitsExistent) {
					processUnitsExistentMap.put(processUnit.getUnit().getId(), processUnit);
				}

				// verifica as unidades que foram/continuam vinculadas
				for (Unit relatedUnit : this.activeUnits(relatedUnits)) {
					ProcessUnit processUnit = processUnitsExistentMap.get(relatedUnit.getId());
					if (processUnit == null) {
						processUnitsExistentMap.remove(relatedUnit.getId());
						processUnit = new ProcessUnit();
						processUnit.setProcess(existent);
						processUnit.setUnit(relatedUnit);
						newProcessUnits.add(processUnit);
						notifiedUnits.add(relatedUnit);
					} else if (processUnit.isDeleted()) {
						processUnitsExistentMap.remove(relatedUnit.getId());
						processUnit.setDeleted(false);
						newProcessUnits.add(processUnit);
					} else {
						processUnitsExistentMap.remove(relatedUnit.getId());
					}
				}

				// persiste as processUnits
				for (ProcessUnit processUnit : newProcessUnits) {
					this.processBS.persist(processUnit);
				}

				//processUnits que foram desvinculadas 
				for (ProcessUnit processUnit : processUnitsExistentMap.values()) {
					if (!processUnit.getUnit().getId().equals(process.getUnit().getId())) {
						processUnit.setDeleted(true);
						this.processBS.persist(processUnit);
					}
				}

				// atualiza e persiste o processo
				this.processBS.releaseFile(existent);
				existent.setFileLink(process.getFileLink());
				existent.setFile(process.getFile());
				existent.setName(process.getName());
				existent.setObjective(process.getObjective());
				this.processBS.persist(existent);
			});
			this.archiveBS.deleteReleased();

			Unit creator = this.processBS.exists(process.getUnit().getId(), Unit.class);
			for (Unit notifiedUnit : notifiedUnits) {
				this.sendMail(notifiedUnit, creator, notifiedUnit.getUser(), existent);
			}
			
			this.success(existent);
		} catch (Throwable ex) {
			LOGGER.error("Unexpected runtime error", ex);
			this.fail(ex);
		}
	}

	/**
	 * Retorna Processos da instituição atual
	 * 
	 * @return <PaginatedList> Process
	 */
	@Get( PATH + "")
	@NoCache
	@Permissioned
	public void listAllProcesses() {
		try {
			if(this.domain == null) {
				this.fail("Instituição não definida");
				return;
			}
			PaginatedList<Process> process= this.processBS.listProcessByCompany(this.domain.getCompany());
			this.success(process);
		} catch (Throwable ex) {
			LOGGER.error("Unexpected runtime error", ex);
			this.fail(ex);
		}
	}
	
	
	
	/**
	 * Troca o anexo recebido no JSON pelo registro gravado, se ele for da instituição atual.
	 *
	 * @param current
	 *            o anexo que o processo já tem: um antigo, sem instituição, não abre, mas não pode impedir a edição
	 */
	private boolean resolveFile(Process process, Archive current) {
		if (process.getFile() == null) {
			if (process.getFileLink() == null) {
				process.setFileLink(""); // o anexo é opcional, mas a coluna não aceita nulo
			}
			return true;
		}
		boolean unchanged = current != null && current.getId().equals(process.getFile().getId());
		Archive archive = unchanged ? current : this.archiveBS.retrieve(process.getFile().getId());
		if (archive == null) {
			this.fail("O arquivo anexado não foi encontrado.");
			return false;
		}
		process.setFile(archive);
		return true;
	}

	/**
	 * Envia email de notificação de nova unidade relacionado a um processo
	 *	@Param Unit relatedUnit
	 *  			Unidade que está sendo relacionada
	 *  @Param Unit unit
	 *  			Unidade do processo
	 *  @Param User user
	 *  		Responsável da unidade relacionada
	 *  @Param Process process
	 *  		Processo relacionado
	 */
	private void sendMail(Unit relatedUnit, Unit unit, User user, Process process) {
		String texto="Prezado(a) "+user.getName()+
				", A sua unidade ["+relatedUnit.getName()+"] foi relacionada ao Processo ["+process.getName()+
				"] com o objetivo ["+process.getObjective()+"] da unidade ["+unit.getName()+"]. O responsável"+
				" por essa unidade é o(a) "+unit.getUser().getName()+
				". Segue em anexo o Processo na qual a sua unidade foi relacionada.";						
		
		String url=this.domain.getBaseUrl()+"/#/forrisco/plan-risk/"+String.valueOf(relatedUnit.getPlanRisk().getId())+"/unit/"+String.valueOf(relatedUnit.getId())+"/info";

		try {
			
			if (process.getFile() != null && process.getFile().getCompany() != null) { // sem instituição, não é entregue a ninguém
				this.notificationBS.sendAttachedNotificationEmail(NotificationType.FORRISCO_PROCESS_CREATED, texto, "aux", user, url, process.getFile());
			}else {
				this.notificationBS.sendNotificationEmail(NotificationType.FORRISCO_PROCESS_CREATED, texto, "aux", user, url);
			}
			
		} catch (Throwable ex) {
			// O processo já foi gravado: a falha no aviso não invalida a operação.
			LOGGER.error("Erro ao avisar a unidade relacionada ao processo.", ex);
		}
	}
}
