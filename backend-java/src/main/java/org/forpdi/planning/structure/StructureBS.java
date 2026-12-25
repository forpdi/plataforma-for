package org.forpdi.planning.structure;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.text.DateFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;

import org.forpdi.core.abstractions.BusinessRuleException;
import org.forpdi.core.company.Company;
import org.forpdi.core.company.CompanyDomain;
import org.forpdi.core.company.CompanyUser;
import org.forpdi.core.event.Current;
import org.forpdi.core.user.User;
import org.forpdi.core.user.UserBS;
import org.forpdi.core.user.auth.UserSession;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.dashboard.manager.LevelInstanceHistory;
import org.forpdi.planning.attribute.AggregateIndicator;
import org.forpdi.planning.attribute.Attribute;
import org.forpdi.planning.attribute.AttributeHelper;
import org.forpdi.planning.attribute.AttributeInstance;
import org.forpdi.planning.attribute.AttributeTypeFactory;
import org.forpdi.planning.attribute.AttributeTypeWrapper;
import org.forpdi.planning.attribute.types.ActionPlanField;
import org.forpdi.planning.attribute.types.BudgetField;
import org.forpdi.planning.attribute.types.ResponsibleField;
import org.forpdi.planning.attribute.types.ScheduleField;
import org.forpdi.planning.attribute.types.SelectField;
import org.forpdi.planning.attribute.types.TableField;
import org.forpdi.planning.attribute.types.enums.Periodicity;
import org.forpdi.planning.fields.FieldsBS;
import org.forpdi.planning.fields.OptionsField;
import org.forpdi.planning.fields.actionplan.ActionPlan;
import org.forpdi.planning.fields.attachment.Attachment;
import org.forpdi.planning.fields.budget.Budget;
import org.forpdi.planning.fields.budget.BudgetDTO;
import org.forpdi.planning.fields.schedule.Schedule;
import org.forpdi.planning.fields.table.TableFields;
import org.forpdi.planning.jobs.GoalDTO;
import org.forpdi.planning.jobs.GoalsGenerationTask;
import org.forpdi.planning.jobs.OnLevelInstanceUpdateTask;
import org.forpdi.planning.plan.Plan;
import org.forpdi.planning.plan.PlanMacro;
import org.forpdi.planning.structure.xml.StructureImporter;
import org.forpdi.system.CriteriaCompanyFilter;
import org.hibernate.Criteria;
import org.hibernate.criterion.Disjunction;
import org.hibernate.criterion.Order;
import org.hibernate.criterion.Projections;
import org.hibernate.criterion.Restrictions;
import org.hibernate.sql.JoinType;
import org.jboss.logging.Logger;

import com.google.common.collect.Lists;

import br.com.caelum.vraptor.boilerplate.HibernateBusiness;
import br.com.caelum.vraptor.boilerplate.bean.PaginatedList;
import br.com.caelum.vraptor.boilerplate.util.GeneralUtils;

/**
 * 
 * @author Renato R. R. de Oliveira
 *
 */
@RequestScoped
public class StructureBS extends HibernateBusiness {
	private static Logger LOGGER = Logger.getLogger(StructureBS.class);
	@Inject
	@Current
	private CompanyDomain domain;
	@Inject
	private FieldsBS fieldsBS;
	@Inject
	private UserSession userSession;
	@Inject
	private UserBS userBS;
	@Inject
	StructureHelper helper;
	@Inject
	AttributeHelper attrHelper;
	@Inject
	private CriteriaCompanyFilter filter;
	@Inject
	private GoalsGenerationTask goalTask;
	@Inject
	private OnLevelInstanceUpdateTask onLevelInstanceUpdateTask;

	private static final int PAGESIZE = 5;

	public static final String SCHEMA;
	static {
		try {
			InputStream xsd = StructureBS.class.getResourceAsStream("/forpdi_structure_1.0.xsd");
			if (xsd == null) {
				throw new RuntimeException("The import Schema couldn't be opened.");
			}
			BufferedReader in = new BufferedReader(new InputStreamReader(xsd, Charset.forName("UTF-8")));
			String line = null;
			StringBuilder str = new StringBuilder();
			while ((line = in.readLine()) != null) {
				str.append(line).append("\n");
			}
			SCHEMA = str.toString();
			xsd.close();
		} catch (IOException ex) {
			throw new RuntimeException(ex);
		}
	}

	/**
	 * Importar o xml da estrutura dos planos.
	 * 
	 * @param xmlFile
	 *            Arquivo xml.
	 * @return structure Estrutura importada.
	 */
	public Structure importStructure(File xmlFile) throws Exception {
		InputStream xml = new FileInputStream(xmlFile);
		StructureImporter importer = new StructureImporter(xml, SCHEMA, this.domain.getCompany());
		xml.close();
		this.dao.execute(importer);
		return importer.getImportedStructure();
	}

	/**
	 * Listar as estruturas.
	 * @return results Lista de estruturas.
	 */
	public PaginatedList<Structure> list() {
		PaginatedList<Structure> results = new PaginatedList<Structure>();
		
		if(this.domain == null) {
			results.setList(new ArrayList<>());
			results.setTotal((long) 0);
			return results;
		}

		Criteria criteria = this.dao.newCriteria(Structure.class).add(Restrictions.eq("deleted", false))
				.add(Restrictions.eq("company", this.domain.getCompany())).addOrder(Order.asc("name"));
		
		/*Criteria criteria = this.dao.newCriteria(Structure.class).setFirstResult(page * PAGESIZE)
				.setMaxResults(PAGESIZE).add(Restrictions.eq("deleted", false))
				.add(Restrictions.eq("company", this.domain.getCompany())).addOrder(Order.asc("name")); */
		
		Criteria counting = this.dao.newCriteria(Structure.class).setProjection(Projections.countDistinct("id"))
				.add(Restrictions.eq("deleted", false)).add(Restrictions.eq("company", this.domain.getCompany()));
		results.setList(this.dao.findByCriteria(criteria, Structure.class));
		results.setTotal((Long) counting.uniqueResult());
		return results;
	}

	/**
	 * Listar os leveis de uma estrutura.
	 * 
	 * @param structure
	 *            Estrutura para buscar os leveis.
	 * @return results Lista de leveis.
	 */
	public PaginatedList<StructureLevel> listLevels(Structure structure) {
		PaginatedList<StructureLevel> results = new PaginatedList<StructureLevel>();
		Criteria criteria = this.dao.newCriteria(StructureLevel.class).add(Restrictions.eq("deleted", false))
				.add(Restrictions.eq("structure", structure)).addOrder(Order.asc("sequence"));
		results.setList(this.dao.findByCriteria(criteria, StructureLevel.class));
		results.setTotal((long) results.getList().size());

		return results;
	}

	/**
	 * Listar os leveis de uma estrutura.
	 * 
	 * @param structure
	 *            Estrutura para buscar os leveis.
	 * @return results Lista de leveis.
	 */
	public List<StructureLevel> listStructureLevels(Structure structure) {
		Criteria criteria = this.dao.newCriteria(StructureLevel.class).add(Restrictions.eq("deleted", false))
				.add(Restrictions.eq("structure", structure)).addOrder(Order.asc("sequence"));

		return this.dao.findByCriteria(criteria, StructureLevel.class);
	}

	public List<StructureLevel> listAllStructuresLevels(List<Structure> structures) {
		if (GeneralUtils.isEmpty(structures)) {
			return Collections.emptyList();
		}
		Criteria criteria = this.dao.newCriteria(StructureLevel.class)
			.add(Restrictions.in("structure", structures))
		;
		return this.dao.findByCriteria(criteria, StructureLevel.class);
	}
	public List<Attribute> listAllAttributes(List<StructureLevel> structureLevels) {
		if (GeneralUtils.isEmpty(structureLevels)) {
			return Collections.emptyList();
		}
		Criteria criteria = this.dao.newCriteria(Attribute.class)
			.add(Restrictions.in("level", structureLevels))
		;
		return this.dao.findByCriteria(criteria, Attribute.class);
	}

	/**
	 * Listar atributos de um level.
	 * 
	 * @param level
	 *            Level de uma estrutura.
	 * @return results Lista de atributos.
	 */
	public PaginatedList<Attribute> listAttributes(StructureLevel level, boolean deleted) {
		PaginatedList<Attribute> results = new PaginatedList<Attribute>();
		Criteria criteria = this.dao.newCriteria(Attribute.class).add(Restrictions.eq("deleted", false))
				.add(Restrictions.eq("level", level)).addOrder(Order.asc("label"));
		results.setList(this.dao.findByCriteria(criteria, Attribute.class));
		results.setTotal((long) results.getList().size());
		return results;
	}
	public PaginatedList<Attribute> listAttributes(StructureLevel level) {
		PaginatedList<Attribute> results = new PaginatedList<Attribute>();
		Criteria criteria = this.dao.newCriteria(Attribute.class)//.add(Restrictions.eq("deleted", false))
				.add(Restrictions.eq("level", level)).addOrder(Order.asc("label"));
		results.setList(this.dao.findByCriteria(criteria, Attribute.class));
		results.setTotal((long) results.getList().size());
		return results;
	}

	/**
	 * Listar atributos de um level para o pdf.
	 * 
	 * @param level
	 *            Level de uma estrutura.
	 * @return results Lista de atributos.
	 */
	public List<Attribute> listAttributesPDF(StructureLevel level) {
		Criteria criteria = this.dao.newCriteria(Attribute.class).add(Restrictions.eq("deleted", false))
				.add(Restrictions.eq("level", level)).addOrder(Order.asc("label"));
		List<Attribute> results = this.dao.findByCriteria(criteria, Attribute.class);
		return results;
	}

	/**
	 * Listar as instâncias de um level.
	 * 
	 * @param structureLevel
	 *            Level de uma estrutura.
	 * @param plan
	 *            Plano de metas.
	 * @param parentId
	 *            Id do level pai.
	 * @return results Lista de instâncias de um level.
	 */
	public PaginatedList<StructureLevelInstance> listLevelsInstance(StructureLevel structureLevel, Plan plan,
			Long parentId) {
		PaginatedList<StructureLevelInstance> results = new PaginatedList<StructureLevelInstance>();
		Criteria criteria = this.dao.newCriteria(StructureLevelInstance.class).add(Restrictions.eq("deleted", false))
				.add(Restrictions.eq("level", structureLevel)).add(Restrictions.eq("plan", plan));

		if (parentId != null)
			criteria.add(Restrictions.eq("parent", parentId));

		results.setList(this.dao.findByCriteria(criteria, StructureLevelInstance.class));
		results.setTotal((long) results.getList().size());
		// LOGGER.info(toSql(criteria));
		return results;
	}

	
	/**
	 * Listar levels de uma instância
	 * @param plan
	 * 		Plano de Metas
	 * @param parentId
	 * 		Id do Plano Macro
	 * @return
	 */
	public PaginatedList<StructureLevelInstance> listLevelsInstance(Plan plan, Long parentId) {
		PaginatedList<StructureLevelInstance> results = new PaginatedList<StructureLevelInstance>();
		Criteria criteria = this.dao.newCriteria(StructureLevelInstance.class)
			.add(Restrictions.eq("deleted", false))
			.add(Restrictions.eq("plan", plan))
			.addOrder(Order.asc("name"))
		;
		if (parentId != null)
			criteria.add(Restrictions.eq("parent", parentId));
		else
			criteria.add(Restrictions.isNull("parent"));

		results.setList(this.dao.findByCriteria(criteria, StructureLevelInstance.class));
		results.setTotal((long) results.getList().size());
		return results;
	}

	/**
	 * Listar as instâncias dos leveis pelo termo da busca.
	 * 
	 * @param macro
	 *            Plano macro.
	 * @param terms
	 *            Termmo da busca.
	 * @param subPlansSelect
	 *            Lista de planos de metas.
	 * @param levelsSelect
	 *            Lista de leveis.
	 * @param ordResult
	 *            Ordem.
	 * @return results Lista de instâncias dos leveis.
	 */
	public List<StructureLevelInstance> listLevelsInstanceTerms(PlanMacro macro, String terms, Long subPlansSelect[],
			Long levelsSelect[], int ordResult) {
		List<StructureLevelInstance> results = new ArrayList<StructureLevelInstance>();
		Criteria criteria = this.dao.newCriteria(StructureLevelInstance.class)
				.createAlias("plan", "plan", JoinType.INNER_JOIN).add(Restrictions.eq("deleted", false))
				.add(Restrictions.eq("plan.parent", macro));
		
		if (terms != null && !terms.isEmpty()) {
			criteria.add(Restrictions.like("name", "%" + terms + "%").ignoreCase());
		}
		
		if (subPlansSelect != null) {
			Disjunction or = Restrictions.disjunction();
			for (int i = 0; i < subPlansSelect.length; i++) {
				or.add(Restrictions.eq("plan.id", subPlansSelect[i]));
			}
			criteria.add(or);
		}
		if (levelsSelect != null) {
			criteria.createAlias("level", "level", JoinType.INNER_JOIN);
			Disjunction or = Restrictions.disjunction();
			for (int i = 0; i < levelsSelect.length; i++) {
				or.add(Restrictions.eq("level.id", levelsSelect[i]));
			}
			criteria.add(or);
		}
		if (ordResult == 1) {
			criteria.addOrder(Order.asc("creation"));
		} else if (ordResult == 2) {
			criteria.addOrder(Order.desc("creation"));
		}
		results = this.dao.findByCriteria(criteria, StructureLevelInstance.class);
		return results;
	}

	/**
	 * Listar as instâncias dos atributos pelo termo da busca.
	 * 
	 * @param macro
	 *            Plano macro.
	 * @param terms
	 *            Termmo da busca.
	 * @param subPlansSelect
	 *            Lista de planos de metas.
	 * @param levelsSelect
	 *            Lista de leveis.
	 * @param ordResult
	 *            Ordem.
	 * @return results Lista de instâncias dos atributos.
	 */
	public List<AttributeInstance> listAttributesTerms(PlanMacro macro, String terms, Long subPlansSelect[],
			Long levelsSelect[], int ordResult) {
		List<AttributeInstance> results = new ArrayList<AttributeInstance>();
		Criteria criteria = this.dao.newCriteria(AttributeInstance.class)
				.createAlias("levelInstance", "levelInstance", JoinType.INNER_JOIN)
				.createAlias("levelInstance.plan", "plan", JoinType.INNER_JOIN).add(Restrictions.eq("deleted", false))
				.add(Restrictions.eq("plan.parent", macro))
				.add(Restrictions.eq("levelInstance.deleted", false));
		
		if (terms != null && !terms.isEmpty()) {
			criteria.add(Restrictions.like("value", "%" + terms + "%").ignoreCase());
		}
		
		if (subPlansSelect != null) {
			Disjunction or = Restrictions.disjunction();
			for (int i = 0; i < subPlansSelect.length; i++) {
				or.add(Restrictions.eq("plan.id", subPlansSelect[i]));
			}
			criteria.add(or);
		}
		if (levelsSelect != null) {
			criteria.createAlias("levelInstance.level", "level", JoinType.INNER_JOIN);
			Disjunction or = Restrictions.disjunction();
			for (int i = 0; i < levelsSelect.length; i++) {
				or.add(Restrictions.eq("level.id", levelsSelect[i]));
			}
			criteria.add(or);
		}
		if (ordResult == 1) {
			criteria.addOrder(Order.asc("levelInstance.creation"));
		} else if (ordResult == 2) {
			criteria.addOrder(Order.desc("levelInstance.creation"));
		}

		results = this.dao.findByCriteria(criteria, AttributeInstance.class);

		return results;
	}

	/**
	 * Listar as instâncias dos leveis pelo responsável.
	 * 
	 * @param users
	 *            Lista de usuários.
	 * @return results Lista de instâncias dos leveis.
	 */
	public List<StructureLevelInstance> listLevelInstancesByResponsible(List<User> users) {
		Map<Long, StructureLevelInstance> results = new LinkedHashMap<>();
		if (!users.isEmpty()) {
			List<String> ids = new ArrayList<>();
			for (User user : users) {
				ids.add(String.valueOf(user.getId()));
			}
			Criteria criteria = this.dao.newCriteria(AttributeInstance.class)
					.createAlias("attribute", "attribute", JoinType.INNER_JOIN)
					.createAlias("levelInstance", "levelInstance", JoinType.INNER_JOIN)
					.createAlias("levelInstance.plan", "plan", JoinType.INNER_JOIN)
					.createAlias("plan.parent", "macro", JoinType.INNER_JOIN)
					.add(Restrictions.in("value", ids))
					.add(Restrictions.eq("deleted", false))
					.add(Restrictions.eq("attribute.deleted", false))
					.add(Restrictions.eq("attribute.type", ResponsibleField.class.getCanonicalName()))
					.add(Restrictions.eq("levelInstance.deleted", false))
					.add(Restrictions.eq("macro.company", this.domain.getCompany()));
			for (AttributeInstance instance : this.dao.findByCriteria(criteria, AttributeInstance.class)) {
				results.put(instance.getLevelInstance().getId(), instance.getLevelInstance());
			}
		}
		return new ArrayList<>(results.values());
	}

	/**
	 * Buscar um nível pelo id.
	 */
	public StructureLevel retrieveById(Long id) {
		return this.dao.exists(id, StructureLevel.class);
	}

	/**
	 * FIXME Remover em versões futuras. Buscar uma instância de um level pelo
	 * id.
	 * 
	 * @deprecated Utilizar o método da helper.
	 */
	@Deprecated
	public StructureLevelInstance retrieveLevelInstance(Long id) {
		return this.helper.retrieveLevelInstance(id);
	}
	
	/**
	 * Buscar uma instância de um level pelo
	 * id.
	 * 
	 */
	public StructureLevelInstance retrieveLevelInstanceNoDeleted(Long id) {
		Criteria criteria = this.dao.newCriteria(StructureLevelInstance.class);
		criteria.add(Restrictions.eq("id", id));
		criteria.add(Restrictions.eq("deleted", false));
		StructureLevelInstance levelInstance = (StructureLevelInstance) criteria.uniqueResult();
		return levelInstance;
	}

	/**
	 * Buscar uma instância de um level para o pdf.
	 * 
	 */
	public StructureLevelInstance retrieveLevelInstancePDF(Long id) {
		Criteria criteria = this.dao.newCriteria(StructureLevelInstance.class);
		criteria.add(Restrictions.eq("id", id));
		criteria.addOrder(Order.asc("id"));
		StructureLevelInstance levelInstance = (StructureLevelInstance) criteria.uniqueResult();
		return levelInstance;
	}

	/**
	 * Listar atributos de um level.
	 * 
	 */
	public List<Attribute> retrieveLevelAttributes(StructureLevel level) {
		Criteria criteria = this.dao.newCriteria(Attribute.class);
		criteria.add(Restrictions.eq("level", level))
		.addOrder(Order.asc("description"));
		List<Attribute> attributes = this.dao.findByCriteria(criteria, Attribute.class);
		return attributes;
	}

	/**
	 * Listar atributos de um level filho.
	 * 
	 */
	public List<Attribute> retrieveLevelSonsAttributes(StructureLevelInstance levelInstance) {
		Criteria criteria = this.dao.newCriteria(Attribute.class);
		criteria.add(Restrictions.eq("level", levelInstance.getLevel()));
		List<Attribute> attributes = this.dao.findByCriteria(criteria, Attribute.class);
		for (Attribute attribute : attributes) {
			// if (attribute.isVisibleInTables()) {
			if (attribute.getAttributeInstances() == null)
				attribute.setAttributeInstances(new ArrayList<AttributeInstance>());
			attribute.getAttributeInstances().add(attrHelper.retrieveAttributeInstance(levelInstance, attribute));
			// }
		}
		return attributes;
	}

	/**
	 * Setar os status das instâncias dos leveis.
	 * 
	 * @param levelInstances
	 *            Lista de instâncias dos leveis.
	 * @param polarity
	 *            Polaridade para cálculo dos status.
	 * 
	 * @throws ParseException
	 */
	public void setGoalStatus(List<StructureLevelInstance> levelInstances, String polarity) throws ParseException {
		for (StructureLevelInstance instance : levelInstances) {
			Number expectedValue = null;
			Number minimumValue = null;
			Number maximumValue = null;
			Number reachedValue = null;
			if (polarity == null)
				polarity = "";
			List<AttributeInstance> attrs = this.listAttributeInstanceByLevel(instance,false);
			for (AttributeInstance attribute : attrs) {
				if (attribute.getAttribute().isFinishDate()) {
					if (instance.isClosed()) {
						DateFormat formatter = new SimpleDateFormat("dd/MM/yyyy");
						Date date = (Date) formatter.parse(attribute.getValue());
						if (instance.getClosedDate().after(date)) {
							instance.setDeadlineStatus(1); // concluído atrasado
						} else {
							instance.setDeadlineStatus(2); // concluído no prazo
						}
					} else {
						Date datenow = new Date();
						/*
						 * removendo hora, minuto, segundo e milissegundos /* da
						 * data atual para comparação
						 */
						Calendar calendar = Calendar.getInstance();
						calendar.setTime(datenow);
						calendar.set(Calendar.HOUR_OF_DAY, 0);
						calendar.set(Calendar.MINUTE, 0);
						calendar.set(Calendar.SECOND, 0);
						calendar.set(Calendar.MILLISECOND, 0);
						datenow = calendar.getTime();
						DateFormat formatter = new SimpleDateFormat("dd/MM/yyyy");
						Date date = (Date) formatter.parse(attribute.getValue());
						if (datenow.after(date)) {
							instance.setDeadlineStatus(3); // atrasado
						} else {
							instance.setDeadlineStatus(4); // em dia
						}
					}
				} else {
					if (attribute.getAttribute().isExpectedField()) {
						expectedValue = attribute.getValueAsNumber();
					} else if (attribute.getAttribute().isMinimumField()) {
						minimumValue = attribute.getValueAsNumber();
					} else if (attribute.getAttribute().isMaximumField()) {
						maximumValue = attribute.getValueAsNumber();
					} else if (attribute.getAttribute().isReachedField()) {
						reachedValue = attribute.getValueAsNumber();
					}
				}

			}

			if (minimumValue != null && maximumValue != null) {
				if (reachedValue == null && instance.getDeadlineStatus() != 3) {
					instance.setProgressStatus(5); // não iniciado
					continue;
				}
				if (polarity.equals("Menor-melhor")) {
					if (reachedValue == null || reachedValue.doubleValue() > minimumValue.doubleValue()) {
						instance.setProgressStatus(1); // abaixo do mínimo
					} else if (reachedValue.doubleValue() <= minimumValue.doubleValue()
							&& reachedValue.doubleValue() > expectedValue.doubleValue()) {
						instance.setProgressStatus(2); // mínimo até o esperado
					} else {
						if (reachedValue.doubleValue() <= expectedValue.doubleValue()
								&& reachedValue.doubleValue() >= maximumValue.doubleValue()) {
							instance.setProgressStatus(3); // suficiente até o
															// máximo
						} else {
							if (reachedValue.doubleValue() < maximumValue.doubleValue()) {
								instance.setProgressStatus(4); // máximo pra
																// cima
							}
						}
					}
				} else {
					if (reachedValue == null || reachedValue.doubleValue() < minimumValue.doubleValue()) {
						instance.setProgressStatus(1); // abaixo do mínimo
					} else if (reachedValue.doubleValue() >= minimumValue.doubleValue()
							&& reachedValue.doubleValue() < expectedValue.doubleValue()) {
						instance.setProgressStatus(2); // mínimo até o esperado
					} else {
						if (reachedValue.doubleValue() >= expectedValue.doubleValue()
								&& reachedValue.doubleValue() <= maximumValue.doubleValue()) {
							instance.setProgressStatus(3); // suficiente até o
															// máximo
						} else {
							if (reachedValue.doubleValue() > maximumValue.doubleValue()) {
								instance.setProgressStatus(4); // máximo pra
																// cima
							}
						}
					}
				}
			} else {
				instance.setProgressStatus(5); // não iniciado
			}
		}
	}

	/**
	 * Seta atributos no plano de ação
	 * @param levelInstance
	 * 			Level Instance
	 * @param attributes
	 * 			Lista de Atributos
	 * @param page
	 * 			Número da página
	 * @param pageSize
	 * 			Tamanho da página
	 * @return
	 */
	public PaginatedList<Attribute> setActionPlansAttributes(StructureLevelInstance levelInstance,
			PaginatedList<Attribute> attributes, Integer page, Integer pageSize,String dtFiltro) throws ParseException {

		Long total = 0L;

		for (Attribute attribute : attributes.getList()) {
			if (attribute.getType().equals(ActionPlanField.class.getCanonicalName())) {
				PaginatedList<ActionPlan> actionPlans = this.fieldsBS.listActionPlansByInstancePagined(levelInstance,
						page, pageSize,dtFiltro);
				attribute.setActionPlans(actionPlans.getList());
				total = total + actionPlans.getTotal();
			}

		}

		attributes.setTotal(total);

		return attributes;
	}

	/**
	 * Setar as instâncias dos atributos na instância de um level.
	 * 
	 * @param levelInstance
	 *            Instância de um level.
	 * @param attributes
	 *            Lista de atributos.
	 * @return attributes Lista de atributos.
	 */
	public List<Attribute> setAttributesInstances(StructureLevelInstance levelInstance, List<Attribute> attributes) {
		for (Attribute attribute : attributes) {
			if (attribute.getType().equals(SelectField.class.getCanonicalName())) {
				PaginatedList<OptionsField> options = this.fieldsBS.getOptionsField(attribute.getId(),false);
				attribute.setOptionLabels(options.getList());
			} else if (attribute.getType().equals(ResponsibleField.class.getCanonicalName())) {
				PaginatedList<User> users = this.userBS.listUsersByCompany();
				attribute.setUsers(users.getList());
			}
			if (attribute.getType().equals(BudgetField.class.getCanonicalName())) {
				List<BudgetDTO> budgetList = this.fieldsBS.getBudgets(levelInstance);
				attribute.setBudgets(budgetList);
			} else if (attribute.getType().equals(ActionPlanField.class.getCanonicalName())) {
				PaginatedList<ActionPlan> actionPlans = this.fieldsBS.listActionPlansByInstance(levelInstance);
				attribute.setActionPlans(actionPlans.getList());
			} else if (attribute.getType().equals(ScheduleField.class.getCanonicalName())) {
				Schedule schedule = this.fieldsBS.scheduleByAttribute(attribute.getId(), false);
				if (schedule != null) {
					schedule.setScheduleInstances(this.fieldsBS.listScheduleInstance(schedule, levelInstance));
				}
				attribute.setSchedule(schedule);
			} else if (attribute.getType().equals(TableField.class.getCanonicalName())) {
				TableFields tableFields = this.fieldsBS.tableFieldsByAttribute(attribute.getId(), false, false);
				if (tableFields != null) {
					tableFields.setTableInstances(this.fieldsBS.listTableInstance(tableFields, levelInstance));
				}
				attribute.setTableFields(tableFields);
			} else {
				AttributeInstance attributeInstance = attrHelper.retrieveAttributeInstance(levelInstance, attribute);
				attribute.setAttributeInstance(null); // o campo é o mesmo em todos os níveis do tipo
				if (attributeInstance != null) {
					AttributeTypeWrapper attributeTypeWrapper = AttributeTypeFactory.getInstance()
							.get(attribute.getType()).getWrapper();
					attribute.setAttributeInstance(attributeInstance.display(attributeTypeWrapper.fromDatabase(attributeInstance.getValue(),
							attributeInstance.getValueAsNumber(), attributeInstance.getValueAsDate())));
				}
			}
		}
		return attributes;
	}

	/**
	 * Buscar um atributo.
	 * 
	 * @param id
	 *            Id do atributo.
	 * @return attribute Atributo.
	 */
	public Attribute retrieveAttribute(Long id) {
		Criteria criteria = this.dao.newCriteria(Attribute.class);
		criteria.add(Restrictions.eq("id", id));
		Attribute attribute = (Attribute) criteria.uniqueResult();
		return attribute;
	}

	/**
	 * Converter valor no formato string para o tipo do atributo.
	 * 
	 * @param attribute
	 *            Atributo.
	 * @param value
	 *            Valor em string.
	 * @return attributeInstance Instância de um atributo.
	 */
	public AttributeInstance valueStringToValueType(Attribute attribute, String value) {
		AttributeInstance attributeInstance = new AttributeInstance();
		AttributeTypeWrapper attributeTypeWrapper = AttributeTypeFactory.getInstance().get(attribute.getType())
				.getWrapper();
		if (value == null) {
			attributeInstance.setValue(null);
			attributeInstance.setValueAsDate(null);
			attributeInstance.setValueAsNumber(null);
		} else {
			attributeInstance.setValue(attributeTypeWrapper.toDatabase(value));

			if (attributeTypeWrapper.isNumerical())
				attributeInstance.setValueAsNumber(attributeTypeWrapper.toDatabaseNumerical(value));
			if (attributeTypeWrapper.isDate()) {
				attributeInstance.setValueAsDate(attributeTypeWrapper.toDatabaseDate(value));
			}
		}
		return attributeInstance;
	}

	/**
	 * Listar instâncias do level filho de um level, por página.
	 * 
	 * @param parentId
	 *            Id da instância do level pai.
	 * @param page
	 *            Número da página desejada.
	 * @return levelInstanceList Lista de instâncias de um level.
	 */
	public PaginatedList<StructureLevelInstance> retrieveLevelInstanceSons(Long parentId, Integer page,
			Integer pageSize) {
		if (page == null || page < 1) {
			page = 1;
		}
		if (pageSize == null) {
			pageSize = PAGESIZE;
		}
		Criteria criteria = this.dao.newCriteria(StructureLevelInstance.class);
		criteria.add(Restrictions.eq("parent", parentId));
		criteria.add(Restrictions.eq("deleted", false));
		criteria.setFirstResult((page - 1) * pageSize);
		criteria.setMaxResults(pageSize);
		Criteria counting = this.dao.newCriteria(StructureLevelInstance.class);
		counting.setProjection(Projections.countDistinct("id"));
		counting.add(Restrictions.eq("deleted", false));
		counting.add(Restrictions.eq("parent", parentId));
		PaginatedList<StructureLevelInstance> result = new PaginatedList<>();

		result.setList(this.dao.findByCriteria(criteria, StructureLevelInstance.class));
		result.setTotal((Long) counting.uniqueResult());
		return result;
	}

	/**
	 * Listar instâncias do level filho de um level.
	 * 
	 * @param parentId
	 *            Id da instância do level pai.
	 * @return levelInstanceList Lista de instâncias de um level.
	 */
	public List<StructureLevelInstance> retrieveLevelInstanceSons(Long parentId) {
		Criteria criteria = this.dao.newCriteria(StructureLevelInstance.class);
		criteria.add(Restrictions.eq("parent", parentId));
		criteria.add(Restrictions.eq("deleted", false));
		List<StructureLevelInstance> levelInstanceList = this.dao.findByCriteria(criteria,
				StructureLevelInstance.class);
		return levelInstanceList;
	}

	/**
	 * Listar instâncias dos leveis pelo plano.
	 * 
	 * @param plan
	 *            Plano de metas.
	 * @return list Lista de instâncias dos leveis.
	 */
	public List<StructureLevelInstance> listLevelInstanceByPlan(Plan plan) {
		Criteria criteria = this.dao.newCriteria(StructureLevelInstance.class);
		criteria.add(Restrictions.eq("plan", plan));
		criteria.add(Restrictions.eq("deleted", false));
		List<StructureLevelInstance> list = this.dao.findByCriteria(criteria, StructureLevelInstance.class);
		return list;
	}
	
	/**
	 * Busca os atributos relacionados com os elementos de uma lista de StructureLevelInstance
	 * 
	 * @param slis lista de StructureLevelInstance
	 * @return lista de AttributeInstance relacionados com lista de StructureLevelInstance
	 */
	public List<AttributeInstance> listAllAttributeInstanceByLevelInstances(List<StructureLevelInstance> slis) {
		if (GeneralUtils.isEmpty(slis)) {
			return Collections.emptyList();
		}
		Criteria criteria = this.dao.newCriteria(AttributeInstance.class);
		criteria.add(Restrictions.in("levelInstance", slis));
		return this.dao.findByCriteria(criteria, AttributeInstance.class);
	}
	
	public List<StructureLevelInstance> listAllLevelInstanceByPlans(List<Plan> plans) {
		if (GeneralUtils.isEmpty(plans)) {
			return Collections.emptyList();
		}
		Criteria criteria = this.dao.newCriteria(StructureLevelInstance.class);
		criteria.add(Restrictions.in("plan", plans))
				.addOrder(Order.asc("parent"));
		
		return this.dao.findByCriteria(criteria, StructureLevelInstance.class);
	}
	
	/**
	 * Listar instâncias dos leveis pelo plano. Inclusive deletados.
	 * 
	 * @param plan
	 *            Plano de metas.
	 * @return list Lista de instâncias dos leveis.
	 */
	public List<StructureLevelInstance> listAllLevelInstanceByPlan(Plan plan) {
		Criteria criteria = this.dao.newCriteria(StructureLevelInstance.class);
		criteria.add(Restrictions.eq("plan", plan));
		return this.dao.findByCriteria(criteria, StructureLevelInstance.class);
	}

	/**
	 * Listar as instâncias do level principal.
	 * 
	 * @param plan
	 *            Plano de metas.
	 * @return list Lista de instâncias.
	 */
	public List<StructureLevelInstance> listRootLevelInstanceByPlan(Plan plan) {
		Criteria criteria = this.dao.newCriteria(StructureLevelInstance.class);
		criteria.add(Restrictions.eq("plan", plan));
		criteria.add(Restrictions.eq("deleted", false));
		criteria.add(Restrictions.isNull("parent"));
		List<StructureLevelInstance> list = this.dao.findByCriteria(criteria, StructureLevelInstance.class);
		return list;
	}

	/**
	 * Listar instâncias dos atributos de um level.
	 * 
	 * @param levelInstance
	 *            Instância de um level.
	 * @return list Lista de instâncias dos atributos.
	 */
	public List<AttributeInstance> listAttributeInstanceByLevel(StructureLevelInstance levelInstance, boolean deleted) {
		Criteria criteria = this.dao.newCriteria(AttributeInstance.class);
		criteria.add(Restrictions.eq("levelInstance", levelInstance));
		criteria.add(Restrictions.eq("deleted", deleted));
		List<AttributeInstance> list = this.dao.findByCriteria(criteria, AttributeInstance.class);
		return list;
	}
	public AttributeInstance listResponsibleAttributeByLevel(StructureLevelInstance levelInstance) {
		Criteria criteria = this.dao.newCriteria(AttributeInstance.class);
		criteria.createAlias("attribute", "attribute", JoinType.INNER_JOIN);
		criteria.add(Restrictions.eq("levelInstance", levelInstance));
		criteria.add(Restrictions.eq("attribute.type", ResponsibleField.class.getCanonicalName()));
		List<AttributeInstance> list = this.dao.findByCriteria(criteria, AttributeInstance.class);
		return GeneralUtils.isEmpty(list) ? null : list.get(0);
	}

	/**
	 * Listar instâncias dos leveis indicador.
	 * 
	 * @param void
	 * 
	 * @return result Lista de instâncias.
	 */
	public PaginatedList<StructureLevelInstance> listIndicators() {
		PaginatedList<StructureLevelInstance> result = new PaginatedList<>();
		Criteria criteria = this.dao.newCriteria(StructureLevel.class)
				.createAlias("structure", "structure", JoinType.INNER_JOIN);
		criteria.add(Restrictions.eq("deleted", false));
		criteria.add(Restrictions.eq("indicator", true));
		List<StructureLevel> levelList = this.filter.filterAndList(criteria, StructureLevel.class, "structure.company");

		List<StructureLevelInstance> list = new ArrayList<>();
		for (StructureLevel level : levelList) {
			Criteria criteria2 = this.dao.newCriteria(StructureLevelInstance.class);
			criteria2.createAlias("plan", "plan", JoinType.INNER_JOIN);
			criteria2.createAlias("plan.parent", "macro", JoinType.INNER_JOIN);
			criteria2.add(Restrictions.eq("deleted", false));
			criteria2.add(Restrictions.eq("level", level));
			criteria2.add(Restrictions.eq("aggregate", false));
			criteria2.add(Restrictions.eq("macro.archived", false));
			criteria2.add(Restrictions.eq("plan.deleted", false)); // a exclusão de um PDI não marca os níveis dele
			criteria2.add(Restrictions.eq("macro.deleted", false));
			list.addAll(this.filter.filterAndList(criteria2, StructureLevelInstance.class, "macro.company"));
		}

		result.setList(list);
		result.setTotal((long) list.size());
		
		
		
		return result;
	}

	/**
	 * Listar instâncias dos leveis objetivo.
	 * 
	 * @param plan
	 *            Plano de metas.
	 * @return result Lista de instâncias.
	 */
	public PaginatedList<StructureLevelInstance> listObjective(Plan plan) {
		PaginatedList<StructureLevelInstance> result = new PaginatedList<>();
		Criteria criteria = this.dao.newCriteria(StructureLevel.class)
				.createAlias("structure", "structure", JoinType.INNER_JOIN);
		criteria.add(Restrictions.eq("deleted", false));
		criteria.add(Restrictions.eq("objective", true));
		List<StructureLevel> levelList = this.filter.filterAndList(criteria, StructureLevel.class, "structure.company");

		List<StructureLevelInstance> list = new ArrayList<>();
		for (StructureLevel level : levelList) {
			Criteria criteria2 = this.dao.newCriteria(StructureLevelInstance.class);
			criteria2.createAlias("plan", "plan", JoinType.INNER_JOIN);
			criteria2.createAlias("plan.parent", "macro", JoinType.INNER_JOIN);
			criteria2.add(Restrictions.eq("deleted", false));
			criteria2.add(Restrictions.eq("level", level));
			criteria2.add(Restrictions.eq("plan", plan));
			list.addAll(this.filter.filterAndList(criteria2, StructureLevelInstance.class, "macro.company"));
		}

		result.setList(list);
		result.setTotal((long) list.size());

		return result;
	}

	/**
	 * Listar instâncias dos leveis objetivo pelo plano macro e/ou plano de
	 * metas.
	 * 
	 * @param macro
	 *            Plano macro.
	 * @param plan
	 *            Plano de metas.
	 * @return result Lista de instâncias do level objetivo.
	 */
	public PaginatedList<StructureLevelInstance> listObjective(PlanMacro macro, Plan plan) {
		PaginatedList<StructureLevelInstance> result = new PaginatedList<>();
		Criteria criteria = this.dao.newCriteria(StructureLevelInstance.class);
		criteria.createAlias("plan", "plan", JoinType.INNER_JOIN);
		criteria.createAlias("level", "structure_level", JoinType.INNER_JOIN);
		criteria.createAlias("plan.parent", "macro", JoinType.INNER_JOIN);
		criteria.add(Restrictions.eq("deleted", false));
		criteria.add(Restrictions.eq("structure_level.deleted", false));
		criteria.add(Restrictions.eq("structure_level.objective", true));
		criteria.add(Restrictions.eq("macro.archived", false));

		if (plan != null) {
			criteria.add(Restrictions.eq("plan", plan));
		} else if (macro != null) {
			criteria.add(Restrictions.eq("plan.parent", macro));
		}

		List<StructureLevelInstance> list = this.filter.filterAndList(criteria, StructureLevelInstance.class,
				"macro.company");
		list = this.filterByResponsible(list);
		result.setList(list);
		result.setTotal((long) list.size());
		return result;
	}

	/**
	 * Listar instâncias dos leveis objetivo sem responsável pelo plano macro
	 * e/ou plano de metas.
	 * 
	 * @param macro
	 *            Plano macro.
	 * @param plan
	 *            Plano de metas.
	 * @return result Lista de instâncias do level objetivo.
	 */
	public PaginatedList<StructureLevelInstance> listObjectiveWithoutResponsible(PlanMacro macro, Plan plan) {
		PaginatedList<StructureLevelInstance> result = new PaginatedList<>();
		Criteria criteria = this.dao.newCriteria(StructureLevelInstance.class);
		criteria.createAlias("plan", "plan", JoinType.INNER_JOIN);
		criteria.createAlias("level", "structure_level", JoinType.INNER_JOIN);
		criteria.createAlias("plan.parent", "macro", JoinType.INNER_JOIN);
		criteria.add(Restrictions.eq("deleted", false));
		criteria.add(Restrictions.eq("structure_level.deleted", false));
		criteria.add(Restrictions.eq("structure_level.objective", true));
		criteria.add(Restrictions.eq("macro.archived", false));

		if (plan != null) {
			criteria.add(Restrictions.eq("plan", plan));
		} else if (macro != null) {
			criteria.add(Restrictions.eq("plan.parent", macro));
		}

		List<StructureLevelInstance> list = this.filter.filterAndList(criteria, StructureLevelInstance.class,
				"macro.company");
		result.setList(list);
		result.setTotal((long) list.size());
		return result;
	}

	/**
	 * Listar instâncias dos leveis objetivo pelos planos de metas.
	 * 
	 * @param plans
	 *            Lista de planos de metas.
	 * @return result Lista de instâncias dos leveis objetivos.
	 */
	public PaginatedList<StructureLevelInstance> listObjective(PaginatedList<Plan> plans) {
		PaginatedList<StructureLevelInstance> result = new PaginatedList<>();
		Criteria criteria = this.dao.newCriteria(StructureLevel.class)
				.createAlias("structure", "structure", JoinType.INNER_JOIN);
		criteria.add(Restrictions.eq("deleted", false));
		criteria.add(Restrictions.eq("objective", true));
		List<StructureLevel> levelList = this.filter.filterAndList(criteria, StructureLevel.class, "structure.company");

		List<StructureLevelInstance> list = new ArrayList<>();
		for (StructureLevel level : levelList) {
			Criteria criteria2 = this.dao.newCriteria(StructureLevelInstance.class);
			criteria2.createAlias("plan", "plan", JoinType.INNER_JOIN);
			criteria2.createAlias("plan.parent", "macro", JoinType.INNER_JOIN);
			criteria2.add(Restrictions.eq("deleted", false));
			criteria2.add(Restrictions.eq("level", level));
			criteria.add(Restrictions.eq("macro.archived", false));
			if (plans != null) {

				List<Plan> planParam = new ArrayList<Plan>();
				for (int i = 0; i < plans.getList().size(); i++) {
					planParam.add(plans.getList().get(i));
				}
				criteria2.add(Restrictions.in("plan", planParam));
			}
			list.addAll(this.filter.filterAndList(criteria2, StructureLevelInstance.class, "macro.company"));
		}

		result.setList(list);
		result.setTotal((long) list.size());

		return result;
	}

	/**
	 * Listar instâncias dos leveis objetivo pelo plano macro.
	 * 
	 * @param macro
	 *            Plano macro.
	 * @return result Lista de instâncias dos leveis objetivos.
	 */
	public PaginatedList<StructureLevelInstance> listObjective(PlanMacro macro) {
		PaginatedList<StructureLevelInstance> result = new PaginatedList<>();
		Criteria criteria = this.dao.newCriteria(Plan.class);
		criteria.createAlias("parent", "macro", JoinType.INNER_JOIN);
		criteria.add(Restrictions.eq("deleted", false));
		criteria.add(Restrictions.eq("parent", macro));
		criteria.add(Restrictions.eq("macro.archived", false));
		List<Plan> plans = this.filter.filterAndList(criteria, Plan.class, "macro.company");

		List<StructureLevelInstance> list = new ArrayList<>();
		for (Plan plan : plans) {
			list.addAll(this.listIndicators(plan).getList());
		}

		result.setList(list);
		result.setTotal((long) list.size());

		return result;
	}

	/**
	 * Duplicar plano de metas.
	 * 
	 * @param plan
	 *            Plano de metas.
	 * @param clone
	 *            Copia do plano de metas.
	 * @param keepContent
	 *            Indicação se é para manter o conteúdo do plano.
	 * @param copies
	 *            Recebe a cópia de cada nível, pelo id do original.
	 * @return boolean Retorna verdadeiro se for duplicado.
	 */
	public boolean duplicatePlanLevelInstance(Plan plan, Plan clone, Boolean keepContent,
			Map<Long, StructureLevelInstance> copies) {
		try {
			List<StructureLevelInstance> levels = this.listLevelInstanceByPlan(plan);
			levels.sort(Comparator.comparing(instance -> instance.getLevel().getSequence()));
			for (StructureLevelInstance instance : levels) {
				if (instance.getParent() != null && !copies.containsKey(instance.getParent())) {
					continue; // nas versões anteriores, o nível de cima podia ser excluído, e este não aparece mais nas telas
				}
				StructureLevelInstance instanceClone = new StructureLevelInstance();
				instanceClone.setLevel(instance.getLevel());
				instanceClone.setName(instance.getName());
				instanceClone.setCreation(new Date());
				instanceClone.setParent(instance.getParent() == null ? null : copies.get(instance.getParent()).getId());
				instanceClone.setPlan(clone);
				instanceClone.setSons(instance.getSons());
				instanceClone.setId(null);
				instanceClone.setAggregate(instance.isAggregate());
				instanceClone.setCalculation(instance.getCalculation());
				
				if (keepContent) {
					instanceClone.setLevelValue(instance.getLevelValue());
					instanceClone.setLevelMinimum(instance.getLevelMinimum());
					instanceClone.setLevelMaximum(instance.getLevelMaximum());
					instanceClone.setClosed(instance.isClosed());
					instanceClone.setClosedDate(instance.getClosedDate());
				}

				this.persist(instanceClone);
				copies.put(instance.getId(), instanceClone);
				if (keepContent && !this.duplicateAttributeInstance(instance, instanceClone)) {
					return false; // a cópia inteira é desfeita
				}
			}
			return true;
		} catch (Exception e) {
			LOGGER.error("Unexpected runtime error", e);
			return false;
		}
	}

	/**
	 * Duplicar a composição dos indicadores agregados. Só pode ser feito depois de copiar todos os planos, porque
	 * um indicador pode ser composto pelos de outro plano. O que era de outro PDI continua sendo.
	 * 
	 * @param copies
	 *            A cópia de cada nível, pelo id do original.
	 */
	public void duplicateAggregateIndicators(Map<Long, StructureLevelInstance> copies) {
		for (Map.Entry<Long, StructureLevelInstance> copy : copies.entrySet()) {
			if (!copy.getValue().isAggregate()) {
				continue;
			}
			for (AggregateIndicator original : this.helper.listIndicators(this.exists(copy.getKey(), StructureLevelInstance.class))) {
				AggregateIndicator component = new AggregateIndicator();
				component.setIndicator(copy.getValue());
				component.setPercentage(original.getPercentage());
				component.setAggregate(copies.getOrDefault(original.getAggregate().getId(), original.getAggregate()));
				this.persist(component);
			}
		}
	}

	/**
	 * Duplicar as instâncias dos atributos.
	 * 
	 * @param instance
	 *            Instância de um level.
	 * @param instanceClone
	 *            Copia da instância do level.
	 * @return boolean Retorna verdadeiro se as instâncias dos atributos foram
	 *         duplicadas.
	 */
	public boolean duplicateAttributeInstance(StructureLevelInstance instance, StructureLevelInstance instanceClone) {
		try {
			List<AttributeInstance> attrList = this.listAttributeInstanceByLevel(instance,false);
			for (AttributeInstance attr : attrList) {
				AttributeInstance attrCopy = new AttributeInstance();
				attrCopy.setAttribute(attr.getAttribute());
				attrCopy.setCreation(new Date());
				attrCopy.setDeleted(false);
				attrCopy.setId(null);
				attrCopy.setLevelInstance(instanceClone);
				attrCopy.setValue(attr.getValue());
				attrCopy.setValueAsDate(attr.getValueAsDate());
				attrCopy.setValueAsNumber(attr.getValueAsNumber());
				this.persist(attrCopy);
			}
			PaginatedList<Attribute> attributes = this.listAttributes(instance.getLevel());
			for (Attribute attribute : attributes.getList()) {
				if (attribute.getType().equals(BudgetField.class.getCanonicalName())) {
					PaginatedList<Budget> budgets = this.fieldsBS.listBudgetsByInstance(instance);
					for (Budget budget : budgets.getList()) {
						Budget budgetCopy = new Budget();
						budgetCopy.setCreation(new Date());
						budgetCopy.setDeleted(false);
						budgetCopy.setLevelInstance(instanceClone);
						budgetCopy.setName(budget.getName());
						budgetCopy.setSubAction(budget.getSubAction());
						budgetCopy.setBudgetElement(budget.getBudgetElement());
						budgetCopy.setCommitted(budget.getCommitted());
						budgetCopy.setRealized(budget.getRealized());
						this.persist(budgetCopy);
					}
				} else if (attribute.getType().equals(ActionPlanField.class.getCanonicalName())) {
					PaginatedList<ActionPlan> list = this.fieldsBS.listActionPlansByInstance(instance);
					for (ActionPlan actionPlan : list.getList()) {
						ActionPlan actionPlanCopy = new ActionPlan();
						actionPlanCopy.setBegin(actionPlan.getBegin());
						actionPlanCopy.setChecked(actionPlan.isChecked());
						actionPlanCopy.setCreation(new Date());
						actionPlanCopy.setDeleted(false);
						actionPlanCopy.setDescription(actionPlan.getDescription());
						actionPlanCopy.setEnd(actionPlan.getEnd());
						actionPlanCopy.setLevelInstance(instanceClone);
						actionPlanCopy.setResponsible(actionPlan.getResponsible());
						this.persist(actionPlanCopy);
					}
				}
			}
			this.fieldsBS.duplicateRows(instance, instanceClone);
			this.fieldsBS.duplicateAttachments(instance, instanceClone);
			return true;
		} catch (Exception e) {
			LOGGER.error("Unexpected runtime error", e);
			return false;
		}
	}

	/**
	 * Buscar o id da estrutura pelo level.
	 * 
	 * @param level
	 *            Level para buscar o id da estrutura.
	 * @return id Id da estrutura encontrada.
	 */
	/**
	 * Buscar o id da estrutura pelo level.
	 * 
	 * @param level
	 *            Level para buscar o id da estrutura.
	 * @return id Id da estrutura encontrada.
	 */
	public Long retrieveStructureIdByLevel(StructureLevel level) {
		return (Long) this.dao.newCriteria(StructureLevel.class).add(Restrictions.eq("id", level.getId()))
				.setProjection(Projections.property("structure.id")).uniqueResult();
	}

	/**
	 * Buscar o próximo level de uma estrutura.
	 * 
	 * @param structure
	 *            Estrutura.
	 * @param sequence
	 *            Número de sequência.
	 * @return structureLevel Próximo level da estrutura encontrado.
	 */
	public StructureLevel retrieveNextLevel(Structure structure, int sequence) {
		Criteria criteria = this.dao.newCriteria(StructureLevel.class);
		criteria.add(Restrictions.eq("deleted", false));
		criteria.add(Restrictions.eq("structure", structure));
		criteria.add(Restrictions.eq("sequence", sequence));
		return (StructureLevel) criteria.uniqueResult();
	}

	/**
	 * Gerar instâncias de um level meta.
	 * 
	 * @param parent
	 *            Id da instância do level pai.
	 * @param plan
	 *            Plano de metas.
	 * @param level
	 *            Level.
	 * @param name
	 *            Nome.
	 * @param responsible
	 *            Responsável.
	 * @param description
	 *            Descrição.
	 * @param expected
	 *            Valor esperado.
	 * @param minimun
	 *            Valor mínimo.
	 * @param maximum
	 *            Valor máximo.
	 * @param periodicity
	 *            Periodicidade.
	 * @param beginDate
	 *            Data de inicio.
	 * @param endDate
	 *            Data de fim.
	 * @return void
	 * 
	 */
	public void goalsGenerateByPeriodicity(Long parent, Plan plan, StructureLevel level, String name,
			String responsible, String description, double expected, double minimum, double maximum, String periodicity,
			Date beginDate, Date endDate) {
		GoalDTO dto = new GoalDTO(parent, plan, level, name, responsible, description, expected, minimum, maximum,
				periodicity, beginDate, endDate);
		goalTask.add(dto);
	}

	/**
	 * Enfileira a instância de nível para atualização das médias e agregações.
	 */
	public void updateLevelValues(StructureLevelInstance levelInstance) {
		this.onLevelInstanceUpdateTask.add(levelInstance);
	}

	/** Um indicador que se agregasse a si mesmo seria recalculado sem parar. */
	public void requireOtherIndicators(StructureLevelInstance owner, List<AggregateIndicator> indicators) {
		for (AggregateIndicator indicator : indicators) {
			if (indicator.isDeleted()) {
				continue; // a tela envia também os que foram retirados
			}
			StructureLevelInstance component = indicator.getAggregate() == null ? null
					: this.retrieveLevelInstance(indicator.getAggregate().getId());
			if (component == null || !component.getLevel().isIndicator() || component.getId().equals(owner.getId())) {
				throw new BusinessRuleException("Um indicador agregado só pode ser composto por outros indicadores.");
			}
		}
	}

	/** Sem isso, um indicador que deixou de ser agregado impediria a exclusão dos que o compunham. */
	public void removeIndicators(StructureLevelInstance owner) {
		Criteria criteria = this.dao.newCriteria(AggregateIndicator.class).add(Restrictions.eq("indicator", owner))
				.add(Restrictions.eq("deleted", false));
		for (AggregateIndicator indicator : this.dao.findByCriteria(criteria, AggregateIndicator.class)) {
			indicator.setDeleted(true);
			this.persist(indicator);
		}
	}

	/**
	 * Salvar as instâncias dos leveis indicador que são agregados a um level
	 * indicador agregado.
	 */
	public void saveIndicators(StructureLevelInstance owner, List<AggregateIndicator> indicators) {
		for (AggregateIndicator indicator : indicators) {
			StructureLevelInstance component = this.retrieveLevelInstance(indicator.getAggregate().getId());
			AggregateIndicator existent = this.retrieveAggregateIndicator(owner, component);
			if (existent == null) {
				indicator.setId(null);
				indicator.setIndicator(owner);
				indicator.setAggregate(component);
				this.persist(indicator);
			} else {
				existent.setPercentage(indicator.getPercentage());
				existent.setDeleted(indicator.isDeleted());
				this.persist(existent);
			}

		}
	}

	/**
	 * Buscar instância de um level indicador agregado.
	 * 
	 * @param indicator
	 *            Instância de um level indicador.
	 * @param aggregate
	 *            Instância de um level indicador agregado.
	 * @return aggregateIndicator Instância do level encontrado.
	 */
	public AggregateIndicator retrieveAggregateIndicator(StructureLevelInstance indicator,
			StructureLevelInstance aggregate) {
		Criteria criteria = this.dao.newCriteria(AggregateIndicator.class);
		criteria.add(Restrictions.eq("indicator", indicator));
		criteria.add(Restrictions.eq("aggregate", aggregate));
		return (AggregateIndicator) criteria.uniqueResult();
	}

	/**
	 * Listar instâncias do level eixo estratégico.
	 * 
	 * @param macro
	 *            Plano macro.
	 * @param plan
	 *            Plano de metas.
	 * @return result Lista de instâncias do level encontradas.
	 */
	public PaginatedList<StructureLevelInstance> listStrategicAxis(PlanMacro macro, Plan plan, Integer page,
			Integer pageSize) {
		if (page == null || page <= 0) {
			page = 1;
		}
		if (pageSize == null || pageSize <= 0) {
			pageSize = PAGESIZE;
		}
		PaginatedList<StructureLevelInstance> result = new PaginatedList<>();
		Criteria criteria = this.dao.newCriteria(StructureLevelInstance.class);
		criteria.createAlias("plan", "plan", JoinType.INNER_JOIN);
		criteria.createAlias("plan.parent", "macro", JoinType.INNER_JOIN);
		criteria.add(Restrictions.eq("deleted", false));
		criteria.add(Restrictions.isNull("parent"));
		criteria.add(Restrictions.eq("macro.archived", false));
		criteria.setFirstResult((page - 1) * pageSize);
		criteria.setMaxResults(pageSize);
		Criteria counting = this.dao.newCriteria(StructureLevelInstance.class);
		counting.createAlias("plan", "plan", JoinType.INNER_JOIN);
		counting.createAlias("plan.parent", "macro", JoinType.INNER_JOIN);
		counting.add(Restrictions.eq("deleted", false));
		counting.add(Restrictions.isNull("parent"));
		counting.add(Restrictions.eq("macro.archived", false));
		counting.setProjection(Projections.countDistinct("id"));

		if (plan != null) {
			criteria.add(Restrictions.eq("plan", plan));
			counting.add(Restrictions.eq("plan", plan));
		}
		if (macro != null) {
			criteria.add(Restrictions.eq("plan.parent", macro));
			counting.add(Restrictions.eq("plan.parent", macro));
		}

		List<StructureLevelInstance> list = this.filter.filterAndList(criteria, StructureLevelInstance.class,
				"macro.company");
		Long total = this.filter.filterAndFind(counting, "macro.company");
		result.setList(list);
		result.setTotal(total);

		return result;
	}

	/**
	 * Listar instâncias do level eixo estratégico.
	 * 
	 * @param macro
	 *            Plano macro.
	 * @param plan
	 *            Plano de metas.
	 * @return result Lista de instâncias do level encontradas.
	 */
	public PaginatedList<StructureLevelInstance> listStrategicAxis(PlanMacro macro, Plan plan) {
		PaginatedList<StructureLevelInstance> result = new PaginatedList<>();
		Criteria criteria = this.dao.newCriteria(StructureLevelInstance.class);
		criteria.createAlias("plan", "plan", JoinType.INNER_JOIN);
		criteria.createAlias("plan.parent", "macro", JoinType.INNER_JOIN);
		criteria.add(Restrictions.eq("deleted", false));
		criteria.add(Restrictions.isNull("parent"));
		criteria.add(Restrictions.eq("macro.archived", false));

		if (plan != null) {
			criteria.add(Restrictions.eq("plan", plan));
		}
		if (macro != null) {
			criteria.add(Restrictions.eq("plan.parent", macro));
		}

		List<StructureLevelInstance> list = this.filter.filterAndList(criteria, StructureLevelInstance.class,
				"macro.company");
		result.setList(list);
		result.setTotal((long) list.size());

		return result;
	}

	/**
	 * Listar instâncias dos leveis meta.
	 * 
	 * @param void
	 * 
	 * @return result Lista de instâncias dos leveis encontradas.
	 */
	public PaginatedList<StructureLevelInstance> listGoals() {
		PaginatedList<StructureLevelInstance> result = new PaginatedList<>();
		Criteria criteria = this.dao.newCriteria(StructureLevelInstance.class);
		criteria.createAlias("level", "level", JoinType.INNER_JOIN);
		criteria.createAlias("plan", "plan", JoinType.INNER_JOIN);
		criteria.createAlias("plan.parent", "macro", JoinType.INNER_JOIN);
		criteria.add(Restrictions.eq("level.goal", true));
		criteria.add(Restrictions.eq("deleted", false));

		List<StructureLevelInstance> list = this.filter.filterAndList(criteria, StructureLevelInstance.class,
				"macro.company");
		result.setList(list);
		result.setTotal((long) list.size());
		return result;
	}

	/**
	 * Listar metas, de acordo a um plano macro, plano, pagina e tamanho de
	 * pagina
	 * 
	 * @param macro,
	 *            plano macro das metas desejadas
	 * @param plan,
	 *            plano das metas desejadas
	 * @param indicator,
	 *            indicador das metas desejadas
	 * @param page,
	 *            número da página das metas
	 * @param pageSize,
	 *            tamanho da página desejada
	 * @return
	 */
	public PaginatedList<StructureLevelInstance> listGoals(PlanMacro macro, Plan plan, StructureLevelInstance indicator,
			Integer page, Integer pageSize) {
		if (page == null || page <= 0) {
			page = 1;
		}
		if (pageSize == null || pageSize <= 0) {
			pageSize = PAGESIZE;
		}		
		PaginatedList<StructureLevelInstance> result = new PaginatedList<>();
		Criteria criteria = this.filterByResponsibleCriteria();	
		criteria.add(Restrictions.eq("level.goal", true));
		criteria.add(Restrictions.eq("macro.archived", false));
		criteria.setProjection(Projections.property("levelInstance"));
		criteria.setFirstResult((page - 1) * pageSize);
		criteria.setMaxResults(pageSize);
		Criteria counting = this.filterByResponsibleCriteria();
		counting.add(Restrictions.eq("level.goal", true));
		counting.add(Restrictions.eq("macro.archived", false));
		counting.setProjection(Projections.countDistinct("levelInstance.id"));

		if (plan != null) {
			criteria.add(Restrictions.eq("levelInstance.plan", plan));
			counting.add(Restrictions.eq("levelInstance.plan", plan));
		} else if (macro != null) {
			criteria.add(Restrictions.eq("plan.parent", macro));
			counting.add(Restrictions.eq("plan.parent", macro));
		}
		if (indicator != null) {
			criteria.add(Restrictions.eq("levelInstance.parent", indicator.getId()));
			counting.add(Restrictions.eq("levelInstance.parent", indicator.getId()));
		}

		List<StructureLevelInstance> list = this.filter.filterAndList(criteria, StructureLevelInstance.class,
				"macro.company");
		Long total = this.filter.filterAndFind(counting, "macro.company");		
		result.setList(list);
		result.setTotal(total);
		return result;
	}

	/**
	 * Listar instâncias dos levels meta pelo plano macro e/ou plano de metas considerando o 
	 * responsável logado
	 * 
	 * @param macro
	 *            Plano macro.
	 * @param plan
	 *            Plano de metas.
	 * @param indicator
	 *            Instância de um level indicador.
	 * @return result Lista de instâncias dos levels encontradas.
	 */
	public PaginatedList<StructureLevelInstance> listGoalsByResponsible(PlanMacro macro, Plan plan) {
		Set<Long> structurelevelIds = this.retrieveChildResponsibleIds();
		if (structurelevelIds.isEmpty()) {
			return new PaginatedList<>(new ArrayList<>(0), 0L);
		}
		Criteria criteria = this.dao.newCriteria(StructureLevelInstance.class)
			.createAlias("level", "level", JoinType.INNER_JOIN)
			.createAlias("plan", "plan", JoinType.INNER_JOIN)
			.createAlias("plan.parent", "macro", JoinType.INNER_JOIN)
			.add(Restrictions.in("id", structurelevelIds))
			.add(Restrictions.eq("level.goal", true));
		if (plan != null) {
			criteria.add(Restrictions.eq("plan", plan));
		} else if (macro != null) {
			criteria.add(Restrictions.eq("plan.parent", macro));
		}
		List<StructureLevelInstance> structureInstances = this.filter.filterAndList(criteria, StructureLevelInstance.class, "macro.company");
		return new PaginatedList<>(structureInstances, (long) structureInstances.size());
	}
	
	/**
	 * Cria uma criteria com uma query para filtrar se o usuário da sessão é o
	 * responsável pelos níveis.
	 * 
	 * @return criteria
	 */
	public Criteria filterByResponsibleCriteria() {
		Criteria criteria = this.dao.newCriteria(AttributeInstance.class);
		criteria.createAlias("levelInstance", "levelInstance", JoinType.RIGHT_OUTER_JOIN);
		criteria.createAlias("attribute", "attribute", JoinType.INNER_JOIN);
		criteria.createAlias("levelInstance.level", "level", JoinType.INNER_JOIN);
		criteria.createAlias("levelInstance.plan", "plan", JoinType.INNER_JOIN);
		criteria.createAlias("plan.parent", "macro", JoinType.INNER_JOIN);
		// A mesma pessoa pode ser responsável por níveis de outras instituições.
		criteria.add(Restrictions.eq("macro.company", this.domain.getCompany()));
		criteria.add(Restrictions.eq("macro.archived", false));
		criteria.add(Restrictions.eq("levelInstance.deleted", false));
		criteria.add(Restrictions.eq("attribute.type", ResponsibleField.class.getCanonicalName()));
		criteria.add(Restrictions.eq("value", this.userSession.getUser().getId().toString()));

		return criteria;
	}
	
	/**
	 * Retorna uma lista dos IDs dos níveis nos quais o usuario logado eh responsavel e seus filhos (se houver)
	 * 
	 * @return allIds, lista de IDs dos níveis
	 */
	public Set<Long> retrieveChildResponsibleIds() {
		Set<Long> allIds = new HashSet<>();

		Criteria criteriaLvl1 = this.filterByResponsibleCriteria();

		criteriaLvl1.setProjection(Projections.property("levelInstance.id"));
		List<Long> idsLevel1 = this.filter.filterAndList(criteriaLvl1, Long.class, "macro.company");
		if (idsLevel1.isEmpty()) {
			return allIds;
		}
		allIds.addAll(idsLevel1);

		Criteria criteriaLvl2 = this.dao.newCriteria(StructureLevelInstance.class);
		criteriaLvl2.add(Restrictions.in("parent", idsLevel1))
			.add(Restrictions.eq("deleted", false))
			.setProjection(Projections.property("id"));
		List<Long> idsLevel2 = this.dao.findByCriteria(criteriaLvl2, Long.class);
		if (idsLevel2.isEmpty()) {
			return allIds;
		}
		allIds.addAll(idsLevel2);

		Criteria criteriaLvl3 = this.dao.newCriteria(StructureLevelInstance.class);
		criteriaLvl3.add(Restrictions.in("parent", idsLevel2))
			.add(Restrictions.eq("deleted", false))
			.setProjection(Projections.property("id"));
		List<Long> idsLevel3 = this.dao.findByCriteria(criteriaLvl3, Long.class);
		if (idsLevel3.isEmpty()) {
			return allIds;
		}
		allIds.addAll(idsLevel3);

		Criteria criteriaLvl4 = this.dao.newCriteria(StructureLevelInstance.class);
		criteriaLvl4.add(Restrictions.in("parent", idsLevel3))
			.add(Restrictions.eq("deleted", false))
			.setProjection(Projections.property("id"));
		List<Long> idsLevel4 = this.dao.findByCriteria(criteriaLvl4, Long.class);
		allIds.addAll(idsLevel4);

		return allIds;
	}

	/**
	 * Listar instâncias dos leveis meta pelo indicador sem filtrar pelo
	 * responsável.
	 * 
	 * @param indicator
	 *            Instância de um level indicador.
	 * @return result Lista de instâncias dos leveis encontradas.
	 */
	public PaginatedList<StructureLevelInstance> listGoalsByIndicatorWithoutResponsible(
			StructureLevelInstance indicator) {
		PaginatedList<StructureLevelInstance> result = new PaginatedList<>();
		Criteria criteria = this.dao.newCriteria(StructureLevelInstance.class);
		criteria.createAlias("level", "level", JoinType.INNER_JOIN);
		criteria.createAlias("plan", "plan", JoinType.INNER_JOIN);
		criteria.createAlias("plan.parent", "macro", JoinType.INNER_JOIN);
		criteria.add(Restrictions.eq("deleted", false));
		criteria.add(Restrictions.eq("level.goal", true));

		if (indicator != null) {
			criteria.add(Restrictions.eq("parent", indicator.getId()));
		}

		List<StructureLevelInstance> list = this.filter.filterAndList(criteria, StructureLevelInstance.class,
				"macro.company");
		result.setList(list);
		result.setTotal((long) list.size());
		return result;
	}

	/**
	 * Listar instâncias dos leveis meta pelo indicador sem filtrar pelo
	 * responsável.
	 * 
	 * @param indicator
	 *            Instância de um level indicador.
	 * @return result Lista de instâncias dos leveis encontradas.
	 */
	public PaginatedList<StructureLevelInstance> listGoalsByIndicatorWithoutResponsible(
			StructureLevelInstance indicator, Integer page, Integer pageSize) {
		if (page == null || page <= 0) {
			page = 1;
		}
		if (pageSize == null || pageSize <= 0) {
			pageSize = PAGESIZE;
		}
		PaginatedList<StructureLevelInstance> result = new PaginatedList<>();
		/*Criteria criteria = this.dao.newCriteria(StructureLevelInstance.class);
		criteria.createAlias("level", "level", JoinType.INNER_JOIN);
		criteria.createAlias("plan", "plan", JoinType.INNER_JOIN);
		criteria.createAlias("plan.parent", "macro", JoinType.INNER_JOIN);
		criteria.add(Restrictions.eq("deleted", false));
		criteria.add(Restrictions.eq("level.goal", true));
		criteria.setFirstResult((page - 1) * pageSize);
		criteria.setMaxResults(pageSize);
		*/
		
		Criteria criteria = this.dao.newCriteria(AttributeInstance.class);
		criteria.createAlias("attribute", "attribute", JoinType.INNER_JOIN);
		criteria.createAlias("levelInstance", "levelInstance", JoinType.INNER_JOIN);
		criteria.createAlias("levelInstance.level", "level", JoinType.INNER_JOIN);
		criteria.createAlias("levelInstance.plan", "plan", JoinType.INNER_JOIN);
		criteria.createAlias("plan.parent", "macro", JoinType.INNER_JOIN);
		criteria.add(Restrictions.eq("attribute.finishDate", true));
		criteria.add(Restrictions.eq("levelInstance.deleted", false));
		criteria.add(Restrictions.eq("level.goal", true));
		criteria.setFirstResult((page - 1) * pageSize);
		criteria.setMaxResults(pageSize);
		criteria.addOrder(Order.asc("valueAsDate"));
		
		
		
		Criteria counting = this.dao.newCriteria(StructureLevelInstance.class);
		counting.createAlias("level", "level", JoinType.INNER_JOIN);
		counting.createAlias("plan", "plan", JoinType.INNER_JOIN);
		counting.createAlias("plan.parent", "macro", JoinType.INNER_JOIN);
		counting.add(Restrictions.eq("deleted", false));
		counting.add(Restrictions.eq("level.goal", true));
		counting.setProjection(Projections.count("id"));

		if (indicator != null) {
			criteria.add(Restrictions.eq("levelInstance.parent", indicator.getId()));
			counting.add(Restrictions.eq("parent", indicator.getId()));
		}
		
		List<AttributeInstance> attList = this.dao.findByCriteria(criteria, AttributeInstance.class);
		List<StructureLevelInstance> list = new ArrayList<StructureLevelInstance>();
		for(AttributeInstance attribute : attList){
			list.add(attribute.getLevelInstance());
		}
		
		/*List<StructureLevelInstance> list = this.filter.filterAndList(criteria, StructureLevelInstance.class,
				"macro.company");*/
		Long total = this.filter.filterAndFind(counting, "macro.company");
		result.setList(list);
		result.setTotal(total);
		return result;
	}

	/**
	 * Listar instâncias dos leveis meta pelo plano macro e/ou plano de metas
	 * sem responsável.
	 * 
	 * @param macro
	 *            Plano macro.
	 * @param plan
	 *            Plano de metas.
	 * @param indicator
	 *            Instância de um level indicador.
	 * @return result Lista de instâncias dos leveis encontradas.
	 */
	public PaginatedList<StructureLevelInstance> listGoalsWithoutResponsible(PlanMacro macro, Plan plan,
			StructureLevelInstance indicator) {
		PaginatedList<StructureLevelInstance> result = new PaginatedList<>();
		Criteria criteria = this.dao.newCriteria(StructureLevelInstance.class);
		criteria.createAlias("level", "level", JoinType.INNER_JOIN);
		criteria.createAlias("plan", "plan", JoinType.INNER_JOIN);
		criteria.createAlias("plan.parent", "macro", JoinType.INNER_JOIN);
		criteria.add(Restrictions.eq("deleted", false));
		criteria.add(Restrictions.eq("level.goal", true));
		criteria.add(Restrictions.eq("macro.archived", false));

		if (plan != null) {
			criteria.add(Restrictions.eq("plan", plan));
		} else if (macro != null) {
			criteria.add(Restrictions.eq("plan.parent", macro));
		}
		if (indicator != null) {
			criteria.add(Restrictions.eq("parent", indicator.getId()));
		}

		List<StructureLevelInstance> list = this.filter.filterAndList(criteria, StructureLevelInstance.class,
				"macro.company");
		result.setList(list);
		result.setTotal((long) list.size());
		return result;
	}

	/**
	 * Listar instâncias dos leveis indicador.
	 * 
	 * @param void
	 * 
	 * @return result Lista de instâncias dos leveis encontradas.
	 */
	public PaginatedList<StructureLevelInstance> listAllIndicators() {
		PaginatedList<StructureLevelInstance> result = new PaginatedList<>();
		
		Criteria criteria = this.dao.newCriteria(PlanMacro.class)
		.add(Restrictions.eq("deleted", false))
		.add(Restrictions.eq("archived", false));
		List<PlanMacro> plansmacro = this.filter.filterAndList(criteria, PlanMacro.class);

		
		if(plansmacro.isEmpty()) {
			result.setList(new ArrayList<>());
			result.setTotal((long) 0);
			return result;
		}
		
		criteria = this.dao.newCriteria(Plan.class)
		.add(Restrictions.eq("deleted", false))
		.add(Restrictions.in("parent", plansmacro));
		List<Plan> plans = this.dao.findByCriteria(criteria, Plan.class);


		criteria = this.dao.newCriteria(StructureLevel.class)
		.createAlias("structure", "structure", JoinType.INNER_JOIN)
		.add(Restrictions.eq("deleted", false))
		.add(Restrictions.eq("indicator", true));
		List<StructureLevel> levelList = this.filter.filterAndList(criteria, StructureLevel.class, "structure.company");

		List<StructureLevelInstance> list = new ArrayList<>();
		criteria = this.dao.newCriteria(StructureLevelInstance.class)
		.createAlias("plan", "plan", JoinType.INNER_JOIN)
		.createAlias("plan.parent", "macro", JoinType.INNER_JOIN)
		.add(Restrictions.eq("macro.archived", false))
		.add(Restrictions.eq("deleted", false))
		.add(Restrictions.in("level", levelList))
		.add(Restrictions.in("plan", plans));
		list.addAll(this.dao.findByCriteria(criteria, StructureLevelInstance.class));

		result.setList(list);
		result.setTotal((long) list.size());

		return result;
	}

	/**
	 * Listar instâncias dos leveis indicador pelo plano macro.
	 * 
	 * @param macro
	 *            Plano macro.
	 * @return result Lista de instâncias dos leveis encontradas.
	 */
	public PaginatedList<StructureLevelInstance> listIndicators(PlanMacro macro) {
		PaginatedList<StructureLevelInstance> result = new PaginatedList<>();
		Criteria criteria = this.dao.newCriteria(Plan.class);
		criteria.add(Restrictions.eq("deleted", false));
		criteria.add(Restrictions.eq("parent", macro));

		List<Plan> plans = this.dao.findByCriteria(criteria, Plan.class);

		List<StructureLevelInstance> list = new ArrayList<>();
		for (Plan plan : plans) {
			list.addAll(this.listIndicators(plan).getList());
		}

		result.setList(list);
		result.setTotal((long) list.size());

		return result;
	}

	/**
	 * Listar instâncias dos orçamentos pelo plano macro e/ou plano de metas.
	 * 
	 * @param macro
	 *            Plano macro.
	 * @param plan
	 *            Plano de metas.
	 * @return result Lista de instâncias dos orçamentos encontrados.
	 */
	public PaginatedList<Budget> listBudgets(PlanMacro macro, Plan plan) {
		PaginatedList<Budget> result = new PaginatedList<>();
		Criteria criteria = this.dao.newCriteria(Budget.class)
				.createAlias("levelInstance", "levelInstance", JoinType.INNER_JOIN)
				.createAlias("levelInstance.plan", "plan", JoinType.INNER_JOIN)
				.add(Restrictions.eq("deleted", false))
				.createAlias("plan.parent", "macro", JoinType.INNER_JOIN)
				.add(Restrictions.eq("macro.archived", false));
		if (plan != null) {
			criteria.add(Restrictions.eq("levelInstance.plan", plan));
		} else if (macro != null) {
			criteria.add(Restrictions.eq("plan.parent", macro));
		}

		List<Budget> budgetList = this.filter.filterAndList(criteria, Budget.class, "macro.company");

		result.setList(budgetList);
		result.setTotal((long) budgetList.size());
		return result;
	}

	/**
	 * Listar instâncias dos leveis indicador pelo plano de metas.
	 * 
	 * @param plan
	 *            Plano de metas.
	 * @return result Lista de instâncias dos leveis encontradas.
	 */
	public PaginatedList<StructureLevelInstance> listIndicators(Plan plan) {
		PaginatedList<StructureLevelInstance> result = new PaginatedList<>();
		Criteria criteria = this.dao.newCriteria(StructureLevel.class)
				.createAlias("structure", "structure", JoinType.INNER_JOIN);
		criteria.add(Restrictions.eq("deleted", false));
		criteria.add(Restrictions.eq("indicator", true));
		List<StructureLevel> levelList = this.filter.filterAndList(criteria, StructureLevel.class, "structure.company");
		

		List<StructureLevelInstance> list = new ArrayList<>();
		for (StructureLevel level : levelList) {
			/*Criteria criteria2 = this.dao.newCriteria(StructureLevelInstance.class)
			.createAlias("plan", "plan", JoinType.INNER_JOIN)
			.createAlias("plan.parent", "macro", JoinType.INNER_JOIN)
			.add(Restrictions.eq("macro.archived", false))
			.add(Restrictions.eq("deleted", false))
			.add(Restrictions.eq("level", level))
			.add(Restrictions.eq("plan", plan));*/
			Criteria criteria2 = this.dao.newCriteria(StructureLevelInstance.class);
					criteria2.createAlias("plan", "plan", JoinType.INNER_JOIN);
					criteria2.createAlias("plan.parent", "macro", JoinType.INNER_JOIN);
					criteria2.add(Restrictions.eq("macro.archived", false));
					criteria2.add(Restrictions.eq("deleted", false));
					criteria2.add(Restrictions.eq("level", level));
					criteria2.add(Restrictions.eq("plan", plan));
			list.addAll(this.dao.findByCriteria(criteria2, StructureLevelInstance.class));
		}

		result.setList(list);
		result.setTotal((long) list.size());

		LOGGER.error(String.valueOf(list.size()));
		
		return result;
	}

	/**
	 * Listar instâncias dos levels indicador pelo plano macro e/ou plan.
	 * 
	 * @param macro
	 *            Plano de macro.
	 * @param plan
	 *            Plano de metas.
	 * @return result Lista de instâncias dos leveis encontradas.
	 */
	public PaginatedList<StructureLevelInstance> listIndicatorsByMacroAndPlan(PlanMacro macro, Plan plan) {
		Criteria criteria = this.dao.newCriteria(StructureLevelInstance.class)
			.createAlias("plan", "plan", JoinType.INNER_JOIN)
			.createAlias("plan.parent", "macro", JoinType.INNER_JOIN)
			.createAlias("level", "level", JoinType.INNER_JOIN)
			.add(Restrictions.eq("level.indicator", true))
			.add(Restrictions.eq("macro.archived", false))
			.add(Restrictions.eq("deleted", false));
		if (plan != null) {
			criteria.add(Restrictions.eq("plan", plan));
		} else if (macro != null) {
			criteria.add(Restrictions.eq("plan.parent", macro));
		}
		List<StructureLevelInstance> structureInstances = this.filter.filterAndList(criteria,
				StructureLevelInstance.class, "macro.company");
		return new PaginatedList<>(structureInstances, (long) structureInstances.size());
	}

	/**
	 * Listar instâncias dos leveis indicador pelo plano macro e/ou plano de
	 * metas e/ou instância de um level ibjetivo.
	 * 
	 * @param macro
	 *            Plano macro.
	 * @param plan
	 *            Plano de metas.
	 * @param objective
	 *            Instância de um level objetivo.
	 * @return result Lista de instâncias dos leveis encontradas.
	 */
	public PaginatedList<StructureLevelInstance> listIndicators(PlanMacro macro, Plan plan,
			StructureLevelInstance objective) {
		PaginatedList<StructureLevelInstance> result = new PaginatedList<>();
		Criteria criteria = this.dao.newCriteria(StructureLevelInstance.class)
				.createAlias("plan", "plan", JoinType.INNER_JOIN).createAlias("level", "level", JoinType.INNER_JOIN)
				.add(Restrictions.eq("deleted", false)).add(Restrictions.eq("level.indicator", true));
		criteria.createAlias("plan.parent", "macro", JoinType.INNER_JOIN);
		criteria.add(Restrictions.eq("macro.archived", false));
		if (plan != null) {
			criteria.add(Restrictions.eq("plan", plan));
		} else if (macro != null) {
			criteria.add(Restrictions.eq("plan.parent", macro));
		}
		if (objective != null) {
			criteria.add(Restrictions.eq("parent", objective.getId()));
		}

		List<StructureLevelInstance> indicatorsList = this.dao.findByCriteria(criteria, StructureLevelInstance.class);
		indicatorsList = this.filterByResponsible(indicatorsList);
		result.setList(indicatorsList);
		result.setTotal((long) indicatorsList.size());
		return result;
	}

	/**
	 * Listar instâncias dos leveis indicador pelo plano macro e/ou plano de
	 * metas e/ou instância de um level ibjetivo.
	 * 
	 * @param macro
	 *            Plano macro.
	 * @param plan
	 *            Plano de metas.
	 * @param objective
	 *            Instância de um level objetivo.
	 * @return result Lista de instâncias dos leveis encontradas.
	 */
	public PaginatedList<StructureLevelInstance> listIndicators(PlanMacro macro, Plan plan,
			StructureLevelInstance objective, Integer page, Integer pageSize) {
		if (page == null || page <= 0) {
			page = 1;
		}
		if (pageSize == null || pageSize <= 0) {
			pageSize = PAGESIZE;
		}
		PaginatedList<StructureLevelInstance> result = new PaginatedList<>();
		Criteria criteria = this.filterByResponsibleCriteria();
		criteria.add(Restrictions.eq("deleted", false));
		criteria.add(Restrictions.eq("level.indicator", true));
		criteria.add(Restrictions.eq("macro.archived", false));
		criteria.setFirstResult((page - 1) * pageSize);
		criteria.setMaxResults(pageSize);
		criteria.setProjection(Projections.property("levelInstance"));
		Criteria counting = this.filterByResponsibleCriteria();
		counting.add(Restrictions.eq("deleted", false));
		counting.add(Restrictions.eq("level.indicator", true));
		counting.add(Restrictions.eq("macro.archived", false));
		counting.setProjection(Projections.countDistinct("levelInstance.id"));

		if (plan != null) {
			criteria.add(Restrictions.eq("levelInstance.plan", plan));
			counting.add(Restrictions.eq("levelInstance.plan", plan));
		} else if (macro != null) {
			criteria.add(Restrictions.eq("plan.parent", macro));
			counting.add(Restrictions.eq("plan.parent", macro));
		}
		if (objective != null) {
			criteria.add(Restrictions.eq("levelInstance.parent", objective.getId()));
			counting.add(Restrictions.eq("levelInstance.parent", objective.getId()));
		}

		result.setList(this.dao.findByCriteria(criteria, StructureLevelInstance.class));
		result.setTotal((long) counting.uniqueResult());
		return result;
	}

	/**
	 * Listar objetivos dos leveis eixo temáticos pelo plano macro e/ou plano de
	 * metas e/ou instância de um level eixo tématico.
	 * 
	 * @param macro
	 *            Plano macro.
	 * @param plan
	 *            Plano de metas.
	 * @param objective
	 *            Instância de um level objetivo.
	 * @return result Lista de instâncias dos leveis encontradas.
	 */
	public PaginatedList<StructureLevelInstance> listObjectivesByThematicAxis(PlanMacro macro, Plan plan,
			StructureLevelInstance thematicAxis) {
		PaginatedList<StructureLevelInstance> result = new PaginatedList<>();
		Criteria criteria = this.dao.newCriteria(StructureLevelInstance.class)
				.createAlias("plan", "plan", JoinType.INNER_JOIN).createAlias("level", "level", JoinType.INNER_JOIN)
				.add(Restrictions.eq("deleted", false)).add(Restrictions.eq("level.objective", true));
		criteria.createAlias("plan.parent", "macro", JoinType.INNER_JOIN);
		criteria.add(Restrictions.eq("macro.archived", false));
		if (plan != null) {
			criteria.add(Restrictions.eq("plan", plan));
		} else if (macro != null) {
			criteria.add(Restrictions.eq("plan.parent", macro));
		}
		if (thematicAxis != null) {
			criteria.add(Restrictions.eq("parent", thematicAxis.getId()));
		}

		List<StructureLevelInstance> objectiveList = this.filter.filterAndList(criteria, StructureLevelInstance.class,
				"macro.company");
		objectiveList = this.filterByResponsible(objectiveList);
		result.setList(objectiveList);
		result.setTotal((long) objectiveList.size());
		return result;
	}

	/**
	 * Listar instâncias dos leveis objetivo pelo plano macro e/ou plano de
	 * metas.
	 * 
	 * @param macro
	 *            Plano macro.
	 * @param plan
	 *            Plano de metas
	 * @return result Lista de instâncias dos leveis encontradas.
	 */
	public PaginatedList<StructureLevelInstance> listObjectives(PlanMacro macro, Plan plan) {
		PaginatedList<StructureLevelInstance> result = new PaginatedList<>();
		Criteria criteria = this.dao.newCriteria(StructureLevelInstance.class)
				.createAlias("plan", "plan", JoinType.INNER_JOIN)
				.createAlias("level", "level", JoinType.INNER_JOIN)
				.add(Restrictions.eq("deleted", false))
				.add(Restrictions.eq("level.objective", true));
		
		if (plan != null) {
			criteria.add(Restrictions.eq("plan", plan));
		} else if (macro != null) {
			criteria.add(Restrictions.eq("plan.parent", macro));
		}else {
			criteria.createAlias("plan.parent", "planMacro", JoinType.INNER_JOIN);
			criteria.add(Restrictions.eq("planMacro.company",this.domain.getCompany()));
		}
		

		List<StructureLevelInstance> objectivesList = this.dao.findByCriteria(criteria, StructureLevelInstance.class);
		objectivesList = this.filterByResponsible(objectivesList);
		result.setList(objectivesList);
		result.setTotal((long) objectivesList.size());
		return result;
	}

	/**
	 * Listar instâncias dos leveis objetivo pelo plano macro.
	 * 
	 * @param macro
	 *            Plano macro.
	 * @return result Lista de instâncias dos leveis encontradas.
	 */
	public PaginatedList<StructureLevelInstance> listObjectives(PlanMacro macro) {
		PaginatedList<StructureLevelInstance> result = new PaginatedList<>();
		Criteria criteria = this.dao.newCriteria(StructureLevelInstance.class)
				.createAlias("plan", "plan", JoinType.INNER_JOIN).createAlias("level", "level", JoinType.INNER_JOIN)
				.add(Restrictions.eq("level.objective", true));
		if (macro != null) {
			criteria.add(Restrictions.eq("plan.parent", macro));
		}

		List<StructureLevelInstance> objectivesList = this.dao.findByCriteria(criteria, StructureLevelInstance.class);
		result.setList(objectivesList);
		result.setTotal((long) objectivesList.size());
		return result;
	}

	/**
	 * Listar as instâncias pais de uma instância de um level.
	 * 
	 * @param levelInstance
	 *            Instância de um level.
	 * @return parents Lista de instâncias dos leveis encontradas.
	 */
	public List<StructureLevelInstance> setParents(StructureLevelInstance levelInstance) {
		List<StructureLevelInstance> parents = new ArrayList<StructureLevelInstance>();
		boolean haveParent = false;
		if (levelInstance.getParent() != null) {
			haveParent = true;
			while (haveParent) {
				levelInstance = this.retrieveLevelInstance(levelInstance.getParent());
				parents.add(levelInstance);
				if (levelInstance.getParent() == null)
					haveParent = false;
			}
		}
		return Lists.reverse(parents);
	}

	/**
	 * Retornar a periodicidade pela instância de um level.
	 * 
	 * @param levelInstance
	 *            Instância de um level.
	 * @return periodicity Periodicidade.
	 */
	public Periodicity getPeriodicityByInstance(StructureLevelInstance levelInstance) {
		Criteria criteria = this.dao.newCriteria(AttributeInstance.class)
				.createAlias("attribute", "attribute", JoinType.INNER_JOIN)
				.add(Restrictions.eq("attribute.periodicityField", true))
				.add(Restrictions.eq("levelInstance", levelInstance));
		AttributeInstance attr = (AttributeInstance) criteria.uniqueResult();

		if (attr == null) {
			return null;
		} else {
			switch (attr.getValue()) {
			case "Diária":
				return Periodicity.DAILY;
			case "Semanal":
				return Periodicity.WEEKLY;
			case "Quinzenal":
				return Periodicity.FORTNIGHTLY;
			case "Mensal":
				return Periodicity.MONTHLY;
			case "Bimestral":
				return Periodicity.BIMONTHLY;
			case "Trimestral":
				return Periodicity.QUARTERLY;
			case "Semestral":
				return Periodicity.SEMIANNUAL;
			case "Anual":
				return Periodicity.ANNUAL;
			case "Bienal":
				return Periodicity.BIENNIAL;
			default:
				return null;
			}
		}
	}

	/**
	 * Filtrar consultas pelo responsável pelas instâncias de um level.
	 * 
	 * @param levelInstances
	 *            Lista de instâncias de um level.
	 * @return levelInstances Lista de instâncias dos leveis após filtro.
	 */
	public List<StructureLevelInstance> filterByResponsible(List<StructureLevelInstance> levelInstances) {
		if (levelInstances.isEmpty() || this.userSession.getAccessLevel() >= AccessLevels.COMPANY_ADMIN.getLevel()) {
			return levelInstances;
		}
		Set<Long> visible = this.idsUnderResponsibility(levelInstances);
		List<StructureLevelInstance> filtered = new ArrayList<>(levelInstances);
		filtered.removeIf(levelInstance -> !visible.contains(levelInstance.getId()));
		return filtered;
	}

	/**
	 * Os níveis, entre estes, em que a pessoa da sessão é responsável por ele, por um filho dele ou por um nível acima.
	 * Só consulta ids: a pessoa também pode ser responsável em outra instituição, cujos registros não podem ser lidos.
	 */
	public Set<Long> idsUnderResponsibility(Collection<StructureLevelInstance> levelInstances) {
		Set<Long> responsibleFor = new HashSet<>();
		Set<Long> parents = new HashSet<>();
		for (Object row : this.dao.newCriteria(AttributeInstance.class)
				.createAlias("attribute", "attribute", JoinType.INNER_JOIN)
				.createAlias("levelInstance", "levelInstance", JoinType.INNER_JOIN)
				.add(Restrictions.eq("attribute.type", ResponsibleField.class.getCanonicalName()))
				.add(Restrictions.eq("value", String.valueOf(this.userSession.getUser().getId())))
				.setProjection(Projections.projectionList().add(Projections.property("levelInstance.id"))
						.add(Projections.property("levelInstance.parent")).add(Projections.property("levelInstance.deleted")))
				.list()) {
			Object[] values = (Object[]) row;
			responsibleFor.add((Long) values[0]);
			if (!Boolean.TRUE.equals(values[2])) {
				parents.add((Long) values[1]);
			}
		}

		Map<Long, Long> parentOf = new HashMap<>();
		Set<Long> unknown = new HashSet<>();
		for (StructureLevelInstance levelInstance : levelInstances) {
			parentOf.put(levelInstance.getId(), levelInstance.getParent());
			unknown.add(levelInstance.getParent());
		}
		Predicate<Long> known = id -> id == null || parentOf.containsKey(id);
		for (unknown.removeIf(known); !unknown.isEmpty(); unknown.removeIf(known)) { // uma consulta por nível da árvore
			Set<Long> next = new HashSet<>();
			unknown.forEach(id -> parentOf.put(id, null));
			for (Object row : this.dao.newCriteria(StructureLevelInstance.class).add(Restrictions.in("id", unknown))
					.setProjection(Projections.projectionList().add(Projections.property("id")).add(Projections.property("parent")))
					.list()) {
				Object[] values = (Object[]) row;
				parentOf.put((Long) values[0], (Long) values[1]);
				next.add((Long) values[1]);
			}
			unknown = next;
		}

		Set<Long> ids = new HashSet<>();
		for (StructureLevelInstance levelInstance : levelInstances) {
			boolean visible = parents.contains(levelInstance.getId());
			for (Long id = levelInstance.getId(); id != null && !visible; id = parentOf.get(id)) {
				visible = responsibleFor.contains(id);
			}
			if (visible) {
				ids.add(levelInstance.getId());
			}
		}
		return ids;
	}

	/**
	 * Verificar se o usuário é responsável por algum level em um instituição.
	 * 
	 * @param id
	 *            Id do usuário.
	 * @param company
	 *            Instituição.
	 * @return boolean Retorna verdadeiro se o usuário for responsável por algum
	 *         level.
	 */
	public boolean isUserResponsibleForSomeLevel(Long id, Company company) {
		Criteria criteria = this.dao.newCriteria(AttributeInstance.class);
		criteria.createAlias("attribute", "attribute", JoinType.INNER_JOIN);
		criteria.createAlias("levelInstance", "levelInstance", JoinType.INNER_JOIN);
		criteria.createAlias("levelInstance.plan", "plan", JoinType.INNER_JOIN);
		criteria.createAlias("plan.parent", "planMacro", JoinType.INNER_JOIN);
		criteria.add(Restrictions.eq("planMacro.company", company));
		criteria.add(Restrictions.eq("attribute.type", ResponsibleField.class.getCanonicalName()));
		criteria.add(Restrictions.eq("value", String.valueOf(id)));

		List<AttributeInstance> attributes = this.dao.findByCriteria(criteria, AttributeInstance.class);

		return attributes.isEmpty() ? false : true;
	}

	/**
	 * Listar instâncias dos leveis filhos para o filtro.
	 * 
	 * @param plan
	 *            Plano de metas.
	 * @param parent
	 *            Id da instância do level pai
	 * @return result Lista de instâncias dos leveis filhos encontradas.
	 */
	public PaginatedList<StructureLevelInstance> retrieveLevelSonsForFilter(Plan plan, Long parent) {
		PaginatedList<StructureLevelInstance> result = new PaginatedList<>();
		Criteria criteria = this.dao.newCriteria(StructureLevelInstance.class);
		criteria.createAlias("plan", "plan", JoinType.INNER_JOIN);
		criteria.createAlias("plan.parent", "macro", JoinType.INNER_JOIN);
		criteria.add(Restrictions.eq("deleted", false));
		criteria.add(Restrictions.eq("macro.archived", false));
		if (plan != null)
			criteria.add(Restrictions.eq("plan", plan));
		if (parent != null)
			criteria.add(Restrictions.eq("parent", parent));
		else
			criteria.add(Restrictions.isNull("parent"));

		List<StructureLevelInstance> list = this.filter.filterAndList(criteria, StructureLevelInstance.class,
				"macro.company");
		result.setList(list);
		result.setTotal((long) list.size());
		return result;
	}

	/**
	 * Listar instâncias dos leveis filhos para o gráfico.
	 * 
	 * @param macro
	 *            Plano macro.
	 * @param plan
	 *            Plano de metas.
	 * @param levelInstance
	 *            Id instância de um level.
	 * @return result Lista de instâncias dos leveis filhos encontradas.
	 */
	public PaginatedList<StructureLevelInstance> retrieveLevelSonsForGraph(PlanMacro macro, Plan plan,
			Long levelInstance) {
		PaginatedList<StructureLevelInstance> result = new PaginatedList<>();
		Criteria criteria = this.dao.newCriteria(StructureLevelInstance.class);
		criteria.createAlias("plan", "plan", JoinType.INNER_JOIN);
		criteria.createAlias("plan.parent", "macro", JoinType.INNER_JOIN);
		criteria.add(Restrictions.eq("deleted", false));
		criteria.add(Restrictions.eq("macro.archived", false));

		if (levelInstance == null)
			criteria.add(Restrictions.isNull("parent"));
		else
			criteria.add(Restrictions.eq("parent", levelInstance));

		if (plan != null)
			criteria.add(Restrictions.eq("plan", plan));
		if (macro != null)
			criteria.add(Restrictions.eq("plan.parent", macro));

		result.setList(this.filter.filterAndList(criteria, StructureLevelInstance.class, "macro.company"));
		result.setTotal(
				(long) this.filter.filterAndList(criteria, StructureLevelInstance.class, "macro.company").size());

		return result;
	}

	/**
	 * Listar instâncias dos leveis filhos para o gráfico.
	 * 
	 * @param macro
	 *            Plano macro.
	 * @param plan
	 *            Plano de metas.
	 * @param levelInstance
	 *            Id instância de um level.
	 * @return result Lista de instâncias dos leveis filhos encontradas.
	 */
	public PaginatedList<StructureLevelInstance> retrieveLevelSonsForGraph(PlanMacro macro, Plan plan,
			Long levelInstance, Integer page, Integer pageSize) {
		if (page == null || page <= 0) {
			page = 1;
		}
		if (pageSize == null || pageSize <= 0) {
			pageSize = PAGESIZE;
		}
		PaginatedList<StructureLevelInstance> result = new PaginatedList<>();
		Criteria criteria = this.dao.newCriteria(StructureLevelInstance.class);
		criteria.createAlias("plan", "plan", JoinType.INNER_JOIN);
		criteria.createAlias("plan.parent", "macro", JoinType.INNER_JOIN);
		criteria.add(Restrictions.eq("deleted", false));
		criteria.add(Restrictions.eq("macro.archived", false));
		criteria.setFirstResult((page - 1) * pageSize);
		criteria.setMaxResults(pageSize);
		Criteria counting = this.dao.newCriteria(StructureLevelInstance.class);
		counting.createAlias("plan", "plan", JoinType.INNER_JOIN);
		counting.createAlias("plan.parent", "macro", JoinType.INNER_JOIN);
		counting.add(Restrictions.eq("deleted", false));
		counting.add(Restrictions.eq("macro.archived", false));
		counting.setProjection(Projections.countDistinct("id"));

		if (levelInstance == null) {
			criteria.add(Restrictions.isNull("parent"));
			counting.add(Restrictions.isNull("parent"));
		} else {
			criteria.add(Restrictions.eq("parent", levelInstance));
			counting.add(Restrictions.eq("parent", levelInstance));
		}

		if (plan != null) {
			criteria.add(Restrictions.eq("plan", plan));
			counting.add(Restrictions.eq("plan", plan));
		}
		if (macro != null) {
			criteria.add(Restrictions.eq("plan.parent", macro));
			counting.add(Restrictions.eq("plan.parent", macro));
		}

		result.setList(this.filter.filterAndList(criteria, StructureLevelInstance.class, "macro.company"));
		result.setTotal((long) this.filter.filterAndFind(counting, "macro.company"));

		return result;
	}

	/**
	 * Verificar se uma instância de um level indicador é agregado a outro.
	 * 
	 * @param aggregate
	 *            Instância de um level indicador agregado.
	 * @return indicator Instância de um level indicador.
	 */
	public StructureLevelInstance isAggregating(StructureLevelInstance aggregated) {
		List<AggregateIndicator> list = this.helper.getAggregatedToIndicators(aggregated);
		if (list.isEmpty())
			return null;

		return list.get(0).getIndicator();
	}

	/**
	 * Buscar um level nos favoritos por usuário e empresa.
	 * 
	 * @param levelInstance
	 *            Instância de um level.
	 * @return favorite Level adicionado como favorito.
	 */
	public FavoriteLevelInstance retrieveFavoriteLevelInstance(StructureLevelInstance levelInstance) {
		CompanyUser companyUser = this.userBS.retrieveCompanyUser(this.userSession.getUser(), this.domain.getCompany());
		Criteria criteria = this.dao.newCriteria(FavoriteLevelInstance.class);
		criteria.add(Restrictions.eq("levelInstance", levelInstance));
		criteria.add(Restrictions.eq("companyUser", companyUser));

		FavoriteLevelInstance favorite = (FavoriteLevelInstance) criteria.uniqueResult();
		return favorite;
	}

	/**
	 * Adicionar um level aos favoritos.
	 * 
	 * @param levelInstance
	 *            Instância de um level.
	 * @return favorite Level adicionado como favorito.
	 */
	public FavoriteLevelInstance saveFavoriteLevelInstance(StructureLevelInstance levelInstance) {
		FavoriteLevelInstance favorite = new FavoriteLevelInstance();
		CompanyUser companyUser = this.userBS.retrieveCompanyUser(this.userSession.getUser(), this.domain.getCompany());
		if (companyUser != null) {
			favorite.setLevelInstance(levelInstance);
			favorite.setCompanyUser(companyUser);
			favorite.setDeleted(false);
			this.persist(favorite);
		}

		return favorite;
	}

	/**
	 * Buscar os favoritos por usuário e empresa.
	 * 
	 * @param macro
	 *            Plano macro.
	 * @return favorites Lista de favoritos.
	 */
	public PaginatedList<FavoriteLevelInstance> listFavoriteLevelInstances(PlanMacro macro) {
		CompanyUser companyUser = this.userBS.retrieveCompanyUser(this.userSession.getUser(), this.domain.getCompany());
		Criteria criteria = this.dao.newCriteria(FavoriteLevelInstance.class);
		criteria.createAlias("levelInstance", "levelInstance");
		criteria.createAlias("levelInstance.plan", "plan");
		criteria.add(Restrictions.eq("plan.parent", macro));
		criteria.add(Restrictions.eq("companyUser", companyUser));
		criteria.add(Restrictions.eq("deleted", false));

		PaginatedList<FavoriteLevelInstance> favorites = new PaginatedList<FavoriteLevelInstance>();
		favorites.setList(this.dao.findByCriteria(criteria, FavoriteLevelInstance.class));
		if (favorites.getList() == null)
			favorites.setList(new ArrayList<FavoriteLevelInstance>());
		return favorites;
	}
	
	/**
	 * Buscar os favoritos por uma instância de um level.
	 * 
	 * @param levelInstance
	 *            Instância de um level.
	 * @return favorites Lista de favoritos.
	 */
	public PaginatedList<FavoriteLevelInstance> listFavoriteByLevelInstance(StructureLevelInstance levelInstance) {
		Criteria criteria = this.dao.newCriteria(FavoriteLevelInstance.class);
		criteria.add(Restrictions.eq("levelInstance", levelInstance));
		criteria.add(Restrictions.eq("deleted", false));
		
		PaginatedList<FavoriteLevelInstance> favorites = new PaginatedList<FavoriteLevelInstance>();
		favorites.setList(this.dao.findByCriteria(criteria, FavoriteLevelInstance.class));
		if (favorites.getList() == null)
			favorites.setList(new ArrayList<FavoriteLevelInstance>());
		return favorites;
	}
	
	/**
	 * Listar o leveis indicadores que estão agregados a um level
	 * indicador agregado.
	 * 
	 * @param aggregate
	 *            Instância de um level indicador agregado.
	 * @return query Lista dos leveis indicadores.
	 */
	public List<AggregateIndicator> listAggregateIndicatorsByAggregate(StructureLevelInstance aggregate) {
		Criteria criteria = this.dao.newCriteria(AggregateIndicator.class);
		criteria.add(Restrictions.eq("indicator", aggregate));
		criteria.add(Restrictions.eq("deleted", false));		
		return this.dao.findByCriteria(criteria, AggregateIndicator.class);
	}
	
	/**
	 * Listar as instãncias dos leveis detalhadas
	 * 
	 * @param levelInstance
	 *            Instância de um level.
	 * @return query Lista das intâncias dos leveis.
	 */
	public List<StructureLevelInstanceDetailed> listLevelInstanceDetailed(StructureLevelInstance levelInstance) {
		int year = LocalDate.now().getYear();
		Criteria criteria = this.dao.newCriteria(StructureLevelInstanceDetailed.class);
		criteria.add(Restrictions.eq("deleted", false));
		criteria.add(Restrictions.eq("levelInstance", levelInstance));
		criteria.add(Restrictions.eq("year", year));

		return this.dao.findByCriteria(criteria, StructureLevelInstanceDetailed.class);
	}
	
	/**
	 * Listar as instãncias dos leveis detalhadas. Inclusive deletados.
	 * 
	 * @param levelInstance
	 *            Instância de um level.
	 * @return query Lista das intâncias dos leveis.
	 */
	public List<StructureLevelInstanceDetailed> listAllLevelInstancesDetailedByLevelInstances(List<StructureLevelInstance> levelInstances) {
		if (GeneralUtils.isEmpty(levelInstances)) {
			return Collections.emptyList();
		}
		Criteria criteria = this.dao.newCriteria(StructureLevelInstanceDetailed.class);
		criteria.add(Restrictions.in("levelInstance", levelInstances));
		return this.dao.findByCriteria(criteria, StructureLevelInstanceDetailed.class);
	}

	public List<ActionPlan> listAllActionPlansByLevelInstances(List<StructureLevelInstance> levelInstances) {
		if (GeneralUtils.isEmpty(levelInstances)) {
			return Collections.emptyList();
		}
		Criteria criteria = this.dao.newCriteria(ActionPlan.class);
		criteria.add(Restrictions.in("levelInstance", levelInstances));
		return this.dao.findByCriteria(criteria, ActionPlan.class);
	}

	public List<AggregateIndicator> listAllAggregateIndicatorsByLevelInstances(List<StructureLevelInstance> levelInstances) {
		if (GeneralUtils.isEmpty(levelInstances)) {
			return Collections.emptyList();
		}
		Criteria criteria = this.dao.newCriteria(AggregateIndicator.class);
		criteria.add(Restrictions.in("aggregate", levelInstances));
		criteria.add(Restrictions.in("indicator", levelInstances));
		return this.dao.findByCriteria(criteria, AggregateIndicator.class);
	}

	public List<Attachment> listAllAttachmentsByLevelInstances(List<StructureLevelInstance> levelInstances) {
		if (GeneralUtils.isEmpty(levelInstances)) {
			return Collections.emptyList();
		}
		Criteria criteria = this.dao.newCriteria(Attachment.class);
		criteria.add(Restrictions.in("levelInstance", levelInstances));
		return this.dao.findByCriteria(criteria, Attachment.class);
	}

	public List<LevelInstanceHistory> listAllLevelInstancesHistoryByLevelInstances(List<StructureLevelInstance> levelInstances) {
		if (GeneralUtils.isEmpty(levelInstances)) {
			return Collections.emptyList();
		}
		Criteria criteria = this.dao.newCriteria(LevelInstanceHistory.class);
		criteria.add(Restrictions.in("levelInstance", levelInstances));
		return this.dao.findByCriteria(criteria, LevelInstanceHistory.class);
	}
}
