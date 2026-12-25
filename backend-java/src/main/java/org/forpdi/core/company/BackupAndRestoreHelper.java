 	package org.forpdi.core.company;

import jakarta.servlet.http.HttpServletRequest;
import com.controladora.base.Controladora;
import org.forpdi.system.FileStorage;
import org.forpdi.system.factory.LegacyPictures;
import org.forpdi.core.properties.SystemConfigs;
import org.forpdi.core.abstractions.BusinessRuleException;
import java.util.function.UnaryOperator;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;

import org.forpdi.core.event.Current;
import org.forpdi.core.user.User;
import org.forpdi.core.user.UserBS;
import org.forpdi.dashboard.manager.LevelInstanceHistory;
import org.forpdi.planning.attribute.AggregateIndicator;
import org.forpdi.planning.attribute.Attribute;
import org.forpdi.planning.attribute.AttributeInstance;
import org.forpdi.planning.attribute.types.Percentage;
import org.forpdi.planning.attribute.types.ResponsibleField;
import org.forpdi.planning.attribute.types.SelectPlan;
import org.forpdi.planning.document.Document;
import org.forpdi.planning.document.DocumentAttribute;
import org.forpdi.planning.document.DocumentBS;
import org.forpdi.planning.document.DocumentSection;
import org.forpdi.planning.fields.FieldsBS;
import org.forpdi.planning.fields.OptionsField;
import org.forpdi.planning.fields.actionplan.ActionPlan;
import org.forpdi.planning.fields.attachment.Attachment;
import org.forpdi.planning.fields.budget.Budget;
import org.forpdi.planning.fields.budget.BudgetBS;
import org.forpdi.planning.fields.budget.BudgetElement;
import org.forpdi.planning.fields.schedule.Schedule;
import org.forpdi.planning.fields.schedule.ScheduleInstance;
import org.forpdi.planning.fields.schedule.ScheduleStructure;
import org.forpdi.planning.fields.schedule.ScheduleValues;
import org.forpdi.planning.fields.table.TableFields;
import org.forpdi.planning.fields.table.TableInstance;
import org.forpdi.planning.fields.table.TableStructure;
import org.forpdi.planning.fields.table.TableValues;
import org.forpdi.planning.plan.Plan;
import org.forpdi.planning.plan.PlanBS;
import org.forpdi.planning.plan.PlanDetailed;
import org.forpdi.planning.plan.PlanMacro;
import org.forpdi.planning.structure.Structure;
import org.forpdi.planning.structure.StructureBS;
import org.forpdi.planning.structure.StructureLevel;
import org.forpdi.planning.structure.StructureLevelInstance;
import org.forpdi.planning.structure.StructureLevelInstanceDetailed;
import org.forpdi.system.Archive;
import org.forpdi.system.ArchiveBS;

import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;

import com.google.gson.ExclusionStrategy;
import com.google.gson.FieldAttributes;
import com.google.gson.Gson;
import com.google.gson.JsonDeserializer;
import com.google.gson.reflect.TypeToken;

import br.com.caelum.vraptor.boilerplate.HibernateBusiness;
import br.com.caelum.vraptor.boilerplate.util.GeneralUtils;
import br.com.caelum.vraptor.serialization.gson.GsonSerializerBuilder;

@RequestScoped
public class BackupAndRestoreHelper extends HibernateBusiness {

	private Gson gson;
	private Gson reader;

	@Inject private PlanBS planBS;
	@Inject private DocumentBS docBS;
	@Inject private StructureBS structureBS;
	@Inject private BudgetBS budgetBS;
	@Inject private CompanyBS companyBS;
	@Inject private UserBS userBS;
	@Inject	private FieldsBS fieldsBS;
	@Inject private ArchiveBS archiveBS;
	@Inject @Current private CompanyDomain domain;
	@Inject private HttpServletRequest request;
	
	@Inject
	public BackupAndRestoreHelper(GsonSerializerBuilder gsonBuilder) {
		gsonBuilder.setWithoutRoot(true);
		gsonBuilder.indented();
		this.gson = gsonBuilder.create();
		this.reader = this.gson.newBuilder().addDeserializationExclusionStrategy(new WithoutAssociations()).create();
	}

	@Deprecated
	protected BackupAndRestoreHelper() {}

	/**
	 * Um backup das versões anteriores cita as imagens dos textos pelo nome que elas tinham, e ele podia ser o mesmo em
	 * todos os servidores: trocar o de um backup de outro servidor mostraria a imagem errada.
	 */
	private void renewPictures(BackupArchive files) throws IOException {
		final String published = this.request.getServletContext().getInitParameter(Controladora.URL_UPLOAD_FILE);
		if (published == null || SystemConfigs.getConfig("store.files", null) == null || !this.isFromThisServer(files)) {
			return;
		}
		final UnaryOperator<String> renewer = LegacyPictures.renewer(this.dao, new FileStorage(published), ArchiveBS.privateStorage());
		this.reader = this.reader.newBuilder().registerTypeAdapter(String.class,
				(JsonDeserializer<String>) (json, type, context) -> renewer.apply(json.getAsString())).create();
	}

	private boolean isFromThisServer(BackupArchive files) {
		final String json = files.preview(Company.class);
		if (!json.trim().startsWith("{")) {
			return false;
		}
		final Company origin = this.reader.fromJson(json, Company.class);
		final List<Object> names = new ArrayList<>();
		this.dao.execute(session -> names.addAll(session.createQuery("select c.name from " + Company.class.getName() + " c where c.id = :id")
				.setParameter("id", origin.getId()).list()));
		return names.contains(origin.getName());
	}

	/** Consultar um plano de outra instituição lança uma exceção. */
	public void requireOwnPlans(List<Long> planMacroIds) {
		this.planBS.listPlanMacrosByIds(planMacroIds);
	}

	/**
	 * consulta o banco e salva as informações em um arquivo
	 *
	 * @throws IOException
	 *
	 */
	public void export(Company company, OutputStream output, List<Long> planMacroIds) throws IOException {
		
		final ZipOutputStream zos = new ZipOutputStream(output);
		zipAdd(zos, Company.class.getSimpleName(), this.gson.toJson(company));
		zos.flush();
		
		final HashMap<Long, Structure> structuresMap = new HashMap<>();
		
		//Exportando os elementos orçamentários
		final List<BudgetElement> budgetElements = this.budgetBS.listAllBudgetElementsByCompany(company);
		if(!GeneralUtils.isEmpty(budgetElements)) {
			for(final BudgetElement budgetElement : budgetElements) {
				budgetElement.setCompany(null);
			}
			zipAdd(zos, BudgetElement.class.getSimpleName(), this.gson.toJson(budgetElements));
			zos.flush();
		}
		
		// Exportando labels customizadas da company
		final List<CompanyMessage> companyMessage = companyBS.retrieveMessages(company);
		if(!GeneralUtils.isEmpty(companyMessage)) {
			companyMessage.forEach(it -> {
				it.setCompany(null);
			});
			zipAdd(zos, CompanyMessage.class.getSimpleName(), this.gson.toJson(companyMessage));
			zos.flush();
		}

		//Exportando os Planos Macro
		final List<PlanMacro> plansMacro = this.planBS.listPlanMacrosByIds(planMacroIds);
		if(!GeneralUtils.isEmpty(plansMacro)) {
			for(final PlanMacro planMacro : plansMacro) {
				planMacro.setCompany(null);
			}
			zipAdd(zos, PlanMacro.class.getSimpleName(), this.gson.toJson(plansMacro));
			zos.flush();
		}
		
		//Exportando os documentos do PDI
		final List<Document> documents = this.docBS.listAllByPlansMacro(plansMacro);
		if(!GeneralUtils.isEmpty(documents)) {
			for (final Document document : documents) {
				document.setExportPlanMacroId(document.getPlan().getId());
				document.setPlan(null);
			}
			zipAdd(zos, Document.class.getSimpleName(), this.gson.toJson(documents));
			zos.flush();
		}

		//Exportando as seções dos documentos
		final List<DocumentSection> documentSections = this.docBS.listAllSectionsByDocuments(documents);
		if(!GeneralUtils.isEmpty(documentSections)) {
			for (final DocumentSection documentSection : documentSections) {
				documentSection.setExportDocumentId(documentSection.getDocument().getId());
				documentSection.setDocument(null);
				if (documentSection.getParent() != null) {
					documentSection.setExportDocumentSectionId(documentSection.getParent().getId());
					documentSection.setParent(null);
				}
			}
			zipAdd(zos, DocumentSection.class.getSimpleName(), this.gson.toJson(documentSections));
			zos.flush();
		}

		//Exportando os atributos das seções dos documentos
		final List<DocumentAttribute> documentAttributes = this.docBS.listAllAttributesBySections(documentSections);
		if(!GeneralUtils.isEmpty(documentAttributes)) {
			for (final DocumentAttribute attr : documentAttributes) {
				attr.setExportDocumentSectionId(attr.getSection().getId());
				if (isResponsible(attr.getType())) {
					attr.setExportResponsibleMail(this.emailOf(attr.getValue()));
				}
				attr.setSection(null);
			}
			zipAdd(zos, DocumentAttribute.class.getSimpleName(), this.gson.toJson(documentAttributes));
			zos.flush();
		}
		
		//Exportando os planos de metas
		final List<Plan> plans = this.planBS.listAllPlansForPlansMacro(plansMacro);
		if(!GeneralUtils.isEmpty(plans)) {
			for (final Plan plan : plans) {
				final Structure structure = plan.getStructure();
				plan.setExportPlanMacroId(plan.getParent().getId());
				plan.setExportStructureId(structure.getId());
				plan.setParent(null);
				plan.setStructure(null);
				if (!structuresMap.containsKey(structure.getId())) {
					structuresMap.put(structure.getId(), structure);
				}
			}
			zipAdd(zos, Plan.class.getSimpleName(), this.gson.toJson(plans));
			zos.flush();
		}
		
		//Exporta plano detalhado
		final List<PlanDetailed> plansDetailed = this.planBS.listAllPlansDetailed(plans);
		if(!GeneralUtils.isEmpty(plansDetailed)) {
			for (final PlanDetailed pd : plansDetailed) {
				pd.setExportPlanId(pd.getPlan().getId());
				pd.setPlan(null);
			}
			zipAdd(zos, PlanDetailed.class.getSimpleName(), this.gson.toJson(plansDetailed));
			zos.flush();
		}
		
		// Exportando estruturas
		final List<Structure> structures = new ArrayList<>(structuresMap.values());
		if (!GeneralUtils.isEmpty(structures)) {
			for (final Structure structure : structures) {
				structure.setCompany(null);
			}
			zipAdd(zos, Structure.class.getSimpleName(), this.gson.toJson(structures));
			zos.flush();
		}
		
		// Exportando níveis de estruturas
		final List<StructureLevel> structureLevels = this.structureBS.listAllStructuresLevels(structures);
		if (!GeneralUtils.isEmpty(structureLevels)) {
			for (final StructureLevel structureLevel : structureLevels) {
				structureLevel.setExportStructureId(structureLevel.getStructure().getId());
				structureLevel.setStructure(null);
			}
			zipAdd(zos, StructureLevel.class.getSimpleName(), this.gson.toJson(structureLevels));
			zos.flush();
		}

		// Exportando atributos
		final List<Attribute> attributes = this.structureBS.listAllAttributes(structureLevels);
		if (!GeneralUtils.isEmpty(attributes)) {
			for (final Attribute attribute : attributes) {
				attribute.setExportStructureLevelId(attribute.getLevel().getId());
				attribute.setLevel(null);
			}
			zipAdd(zos, Attribute.class.getSimpleName(), this.gson.toJson(attributes));
			zos.flush();
		}
		
		//Exportando as estruturas level instance necessárias.
		final List<StructureLevelInstance> structureLevelInstances = this.structureBS.listAllLevelInstanceByPlans(plans);
		if(!GeneralUtils.isEmpty(structureLevelInstances)) {
			for (final StructureLevelInstance sli : structureLevelInstances) {
				sli.setExportLevelId(sli.getLevel().getId());
				sli.setExportPlanId(sli.getPlan().getId());
				sli.setLevel(null);
				sli.setPlan(null);
				
				final AttributeInstance responsible = this.structureBS.listResponsibleAttributeByLevel(sli);
				if (responsible != null && isId(responsible.getValue())) {
					User user = this.userBS.existsByUser(Long.parseLong(responsible.getValue()));
					if (user != null) {
						sli.setExportResponsibleMail(user.getEmail());
					} else {
						LOGGER.warn("User not found: id = " + responsible.getValue());
					}
				}
			}
			zipAdd(zos, StructureLevelInstance.class.getSimpleName(), this.gson.toJson(structureLevelInstances));
			zos.flush();
		}

		//Exportando os detalhes das estruturas level instance.
		final List<StructureLevelInstanceDetailed> structureLevelInstancesDetailed =
			this.structureBS.listAllLevelInstancesDetailedByLevelInstances(structureLevelInstances);
		if(!GeneralUtils.isEmpty(structureLevelInstancesDetailed)) {
			for (final StructureLevelInstanceDetailed slid : structureLevelInstancesDetailed) {
				slid.setExportStructureLevelInstanceId(slid.getLevelInstance().getId());
				slid.setLevelInstance(null);
			}
			zipAdd(zos, StructureLevelInstanceDetailed.class.getSimpleName(), this.gson.toJson(structureLevelInstancesDetailed));
			zos.flush();
		}

		//Exportando o histórico das estruturas level instance.
		final List<LevelInstanceHistory> levelInstancesHistory =
			this.structureBS.listAllLevelInstancesHistoryByLevelInstances(structureLevelInstances);
		if(!GeneralUtils.isEmpty(levelInstancesHistory)) {
			for (final LevelInstanceHistory lih : levelInstancesHistory) {
				lih.setExportStructureLevelInstanceId(lih.getLevelInstance().getId());
				lih.setLevelInstance(null);
			}
			zipAdd(zos, LevelInstanceHistory.class.getSimpleName(), this.gson.toJson(levelInstancesHistory));
			zos.flush();
		}

		//Exportando os planos de ação
		final List<ActionPlan> actionPlans = this.structureBS.listAllActionPlansByLevelInstances(structureLevelInstances);
		if(!GeneralUtils.isEmpty(actionPlans)) {
			for (final ActionPlan actionPlan : actionPlans) {
				actionPlan.setExportStructureLevelInstanceId(actionPlan.getLevelInstance().getId());
				actionPlan.setLevelInstance(null);
			}
			zipAdd(zos, ActionPlan.class.getSimpleName(), this.gson.toJson(actionPlans));
			zos.flush();
		}

		//Exportando os indicadores agregados
		final List<AggregateIndicator> aggregateIndicators = this.structureBS.listAllAggregateIndicatorsByLevelInstances(structureLevelInstances);
		if(!GeneralUtils.isEmpty(aggregateIndicators)) {
			for (final AggregateIndicator aggregateIndicator : aggregateIndicators) {
				aggregateIndicator.setExportAggregateId(aggregateIndicator.getAggregate().getId());
				aggregateIndicator.setExportIndicatorId(aggregateIndicator.getIndicator().getId());
				aggregateIndicator.setAggregate(null);
				aggregateIndicator.setIndicator(null);
			}
			zipAdd(zos, AggregateIndicator.class.getSimpleName(), this.gson.toJson(aggregateIndicators));
			zos.flush();
		}

		//Exportando os anexos
		final List<Attachment> attachments = this.structureBS.listAllAttachmentsByLevelInstances(structureLevelInstances);
		if(!GeneralUtils.isEmpty(attachments)) {
			for (final Attachment attachment : attachments) {
				attachment.setExportStructureLevelInstanceId(attachment.getLevelInstance().getId());
				attachment.setLevelInstance(null);
				if (attachment.getAuthor() != null) {
					attachment.setExportAuthorMail(attachment.getAuthor().getEmail());
				} else {
					attachment.setExportAuthorMail("");
				}
				attachment.setAuthor(null);
			}
			zipAdd(zos, Attachment.class.getSimpleName(), this.gson.toJson(attachments));
			zos.flush();
		}

		//Exportando os orçamentos
		final List<Budget> budgets = this.budgetBS.listAllBudgetsByElementsAndLevelInstances(budgetElements, structureLevelInstances);
		if(!GeneralUtils.isEmpty(budgets)) {
			for(final Budget budget : budgets) {
				budget.setExportBudgetElementId(budget.getBudgetElement().getId());
				budget.setExportStructureLevelInstanceId(budget.getLevelInstance().getId());
				budget.setBudgetElement(null);
				budget.setLevelInstance(null);
			}
			zipAdd(zos, Budget.class.getSimpleName(), this.gson.toJson(budgets));
			zos.flush();
		}
		
		//Exportando as instância de atributos
		final List<AttributeInstance> attributeInstances = this.structureBS.listAllAttributeInstanceByLevelInstances(structureLevelInstances);
		if(!GeneralUtils.isEmpty(attributeInstances)) {
			for (final AttributeInstance attrInstance : attributeInstances) {
				attrInstance.setExportAttributeId(attrInstance.getAttribute().getId());
				attrInstance.setExportStructureLevelInstanceId(attrInstance.getLevelInstance().getId());
				if (isResponsible(attrInstance.getAttribute().getType())) {
					attrInstance.setExportResponsibleMail(this.emailOf(attrInstance.getValue()));
				}
				attrInstance.setAttribute(null);
				attrInstance.setLevelInstance(null);
			}
			zipAdd(zos, AttributeInstance.class.getSimpleName(), this.gson.toJson(attributeInstances));
			zos.flush();
		}

		//Exportando as opções do select field
		final List<OptionsField> optionsFields = this.fieldsBS.listOptionsFieldsByAttrsAndDocAttrs(attributes, documentAttributes);
		if(!GeneralUtils.isEmpty(optionsFields)) {
			zipAdd(zos, OptionsField.class.getSimpleName(), this.gson.toJson(optionsFields));
			zos.flush();
		}

		//Exportando os cronogramas
		final List<Schedule> schedules = this.fieldsBS.listSchedulesByAttrsAndDocAttrs(attributes, documentAttributes);
		if(!GeneralUtils.isEmpty(schedules)) {
			for (Schedule schedule : schedules) {
				schedule.setScheduleInstances(null);
				schedule.setScheduleStructures(null);
			}
			zipAdd(zos, Schedule.class.getSimpleName(), this.gson.toJson(schedules));
			zos.flush();
		}
		
		//Exportando os instâncias de cronogramas
		final Set<Long> levelIds = structureLevelInstances.stream().map(level -> level.getId()).collect(Collectors.toSet());
		final List<ScheduleInstance> scheduleInstances = new ArrayList<>(this.fieldsBS.listAllScheduleInstancesBySchedules(schedules));
		scheduleInstances.removeIf(row -> isOfAnotherLevel(row.getLevelInstanceId(), levelIds));
		if(!GeneralUtils.isEmpty(scheduleInstances)) {
			for (final ScheduleInstance scheduleInstance : scheduleInstances) {
				scheduleInstance.setExportScheduleId(scheduleInstance.getSchedule().getId());
				scheduleInstance.setSchedule(null);
			}
			zipAdd(zos, ScheduleInstance.class.getSimpleName(), this.gson.toJson(scheduleInstances));
			zos.flush();
		}
		
		//Exportando os estruturas de cronogramas
		final List<ScheduleStructure> scheduleStructures = this.fieldsBS.listAllScheduleStructuresBySchedules(schedules);
		if(!GeneralUtils.isEmpty(scheduleStructures)) {
			for (final ScheduleStructure scheduleStructure : scheduleStructures) {
				scheduleStructure.setExportScheduleId(scheduleStructure.getSchedule().getId());
				scheduleStructure.setSchedule(null);
			}
			zipAdd(zos, ScheduleStructure.class.getSimpleName(), this.gson.toJson(scheduleStructures));
			zos.flush();
		}

		//Exportando os valores de cronogramas
		if (!GeneralUtils.isEmpty(scheduleInstances) && !GeneralUtils.isEmpty(scheduleStructures)) {
			final List<ScheduleValues> scheduleValues = this.fieldsBS.listAllScheduleValuesByInstancesAndStructures(scheduleInstances, scheduleStructures);
			if(!GeneralUtils.isEmpty(scheduleValues)) {
				for (final ScheduleValues scheduleValue : scheduleValues) {
					scheduleValue.setExportScheduleInstanceId(scheduleValue.getScheduleInstance().getId());
					scheduleValue.setExportScheduleStructureId(scheduleValue.getScheduleStructure().getId());
					if (isResponsible(scheduleValue.getScheduleStructure().getType())) {
						scheduleValue.setExportResponsibleMail(this.emailOf(scheduleValue.getValue()));
					}
					scheduleValue.setScheduleInstance(null);
					scheduleValue.setScheduleStructure(null);
				}
				zipAdd(zos, ScheduleValues.class.getSimpleName(), this.gson.toJson(scheduleValues));
				zos.flush();
			}
		}

		//Exportando as tabelas
		final List<TableFields> tableFields = this.fieldsBS.listTableFieldsByAttrsAndDocAttrs(attributes, documentAttributes);
		if(!GeneralUtils.isEmpty(tableFields)) {
			for (TableFields tableField : tableFields) {
				tableField.setTableInstances(null);
				tableField.setTableStructures(null);
			}
			zipAdd(zos, TableFields.class.getSimpleName(), this.gson.toJson(tableFields));
			zos.flush();
		}
		
		//Exportando os instâncias de tabelas
		final List<TableInstance> tableInstances = new ArrayList<>(this.fieldsBS.listAllTableInstancesByTableFields(tableFields));
		tableInstances.removeIf(row -> isOfAnotherLevel(row.getLevelInstanceId(), levelIds));
		if(!GeneralUtils.isEmpty(tableInstances)) {
			for (final TableInstance tableInstance : tableInstances) {
				tableInstance.setExportTableFieldsId(tableInstance.getTableFields().getId());
				tableInstance.setTableFields(null);
				tableInstance.setTableValues(null);
			}
			zipAdd(zos, TableInstance.class.getSimpleName(), this.gson.toJson(tableInstances));
			zos.flush();
		}

		//Exportando os estruturas de tabelas
		final List<TableStructure> tableStructures = this.fieldsBS.listAllTableStructuresByTableFields(tableFields);
		if(!GeneralUtils.isEmpty(tableStructures)) {
			for (final TableStructure tableStructure : tableStructures) {
				tableStructure.setExportTableFieldsId(tableStructure.getTableFields().getId());
				tableStructure.setTableFields(null);
			}
			zipAdd(zos, TableStructure.class.getSimpleName(), this.gson.toJson(tableStructures));
			zos.flush();
		}
		
		//Exportando os valores de tabelas
		if (!GeneralUtils.isEmpty(tableInstances) && !GeneralUtils.isEmpty(tableStructures)) {
			final List<TableValues> tableValues = this.fieldsBS.listAllTableValuesByInstancesAndStructures(tableInstances, tableStructures);
			if(!GeneralUtils.isEmpty(tableValues)) {
				for (final TableValues tableValue : tableValues) {
					tableValue.setExportTableInstanceId(tableValue.getTableInstance().getId());
					tableValue.setExportTableStructureId(tableValue.getTableStructure().getId());
					if (isResponsible(tableValue.getTableStructure().getType())) {
						tableValue.setExportResponsibleMail(this.emailOf(tableValue.getValue()));
					}
					tableValue.setTableInstance(null);
					tableValue.setTableStructure(null);
				}
				zipAdd(zos, TableValues.class.getSimpleName(), this.gson.toJson(tableValues));
				zos.flush();
			}
		}
		
		zos.close();
	}


	/**
	 * adiciona dados ao banco a partir do arquivo
	 * 
	 * @param file arquivo a ser importado
	 * 
	 * @throws IOException
	 * 
	 */
	public void restore(InputStream file) throws IOException {
		final Company company = this.domain.getCompany();
		if (company == null) {
			throw new BusinessRuleException("Você precisa criar uma instituição e um domínio antes de importar dados.");
		}
		
		final BackupArchive files = BackupArchive.read(file);
		this.renewPictures(files);
		final Map<Long, BudgetElement> budgetElements = new LinkedHashMap<>();
		final Map<Long, PlanMacro> plansMacro = new LinkedHashMap<>();
		final Map<Long, Document> documents = new LinkedHashMap<>();
		final Map<Long, DocumentSection> documentSections = new LinkedHashMap<>();
		final Map<Long, DocumentAttribute> documentAttributes = new LinkedHashMap<>();
		final Map<Long, Structure> structures = new LinkedHashMap<>();
		final Map<Long, StructureLevel> structureLevels = new LinkedHashMap<>();
		final Map<Long, Attribute> attributes = new LinkedHashMap<>();
		final Map<Long, Plan> plans = new LinkedHashMap<>();
		final Map<Long, StructureLevelInstance> structureLevelInstances = new LinkedHashMap<>();
		final Map<Long, Schedule> schedules = new LinkedHashMap<>();
		final Map<Long, ScheduleInstance> scheduleInstances = new LinkedHashMap<>();
		final Map<Long, ScheduleStructure> scheduleStructures = new LinkedHashMap<>();
		final Map<Long, TableFields> tableFields = new LinkedHashMap<>();
		final Map<Long, TableInstance> tableInstances = new LinkedHashMap<>();
		final Map<Long, TableStructure> tableStructures = new LinkedHashMap<>();
		

		final Responsibles responsibles = new Responsibles(files);

		this.dao.execute((session) -> {
			String content;
			
			// Importando elementos orçamentários
			content = files.json(BudgetElement.class);
			List<BudgetElement> budgetElementsList = this.reader.fromJson(content, new TypeToken<List<BudgetElement>>() {}.getType());
			if (!GeneralUtils.isEmpty(budgetElementsList)) {
				// Dois elementos com a mesma subação confundiriam as telas, que a usam para escolher.
				budgetElementsList.forEach((budgetElement) -> {
					final Long oldId = budgetElement.getId();
					final BudgetElement same = budgetElement.isDeleted() ? null
							: this.budgetBS.budgetElementExistsBySubActionAndCompany(budgetElement.getSubAction(), company);
					if (same != null) {
						budgetElements.put(oldId, same);
						return;
					}
					budgetElement.setId(null);
					budgetElement.setCompany(company);
					session.persist(budgetElement);
					budgetElements.put(oldId, budgetElement);
				});
			}

			// Importando mensagens customizadas
			content = files.json(CompanyMessage.class);
			List<CompanyMessage> companyMessagesList = this.reader.fromJson(content, new TypeToken<List<CompanyMessage>>() {}.getType());
			if (!GeneralUtils.isEmpty(companyMessagesList)) {
				companyMessagesList.forEach((companyMessage) -> {
					this.companyBS.updateMessageOverlay(session, company, companyMessage.getMessageKey(), companyMessage.getMessageValue());
				});
			}
			
			// Importando os planos macro
			content = files.json(PlanMacro.class);
			List<PlanMacro> plansMacroList = this.reader.fromJson(content, new TypeToken<List<PlanMacro>>() {}.getType());
			if (!GeneralUtils.isEmpty(plansMacroList)) {
				plansMacroList.forEach((planMacro) -> {
					final Long oldId = planMacro.getId();
					planMacro.setId(null);
					planMacro.setCompany(company);
					session.persist(planMacro);
					plansMacro.put(oldId, planMacro);
				});
			}

			// Importando os documentos
			content = files.json(Document.class);
			List<Document> documentsList = this.reader.fromJson(content, new TypeToken<List<Document>>() {}.getType());
			if (!GeneralUtils.isEmpty(documentsList)) {
				documentsList.forEach((document) -> {
					final Long oldId = document.getId();
					document.setId(null);
					document.setPlan(plansMacro.get(document.getExportPlanMacroId()));
					session.persist(document);
					documents.put(oldId, document);
				});
			}

			// Importando as seções dos documentos
			content = files.json(DocumentSection.class);
			List<DocumentSection> documentSectionsList = this.reader.fromJson(content, new TypeToken<List<DocumentSection>>() {}.getType());
			if (!GeneralUtils.isEmpty(documentSectionsList)) {
				documentSectionsList.forEach((documentSection) -> {
					final Long oldId = documentSection.getId();
					documentSection.setId(null);
					documentSection.setDocument(documents.get(documentSection.getExportDocumentId()));
					session.persist(documentSection);
					documentSections.put(oldId, documentSection);
				});
				documentSectionsList.forEach((documentSection) -> {
					documentSection.setParent(documentSections.get(documentSection.getExportDocumentSectionId()));
					session.persist(documentSection);
				});
			}

			// Importando os atributos dos documentos
			content = files.json(DocumentAttribute.class);
			List<DocumentAttribute> documentAttributesList = this.reader.fromJson(content, new TypeToken<List<DocumentAttribute>>() {}.getType());
			if (!GeneralUtils.isEmpty(documentAttributesList)) {
				documentAttributesList.forEach((documentAttribute) -> {
					final Long oldId = documentAttribute.getId();
					documentAttribute.setId(null);
					documentAttribute.setSection(documentSections.get(documentAttribute.getExportDocumentSectionId()));
					if (isResponsible(documentAttribute.getType())) {
						final User user = responsibles.find(documentAttribute.getValue(), documentAttribute.getExportResponsibleMail());
						documentAttribute.setValue(user == null ? null : user.getId().toString());
						documentAttribute.setValueAsNumber(null);
					}
					session.persist(documentAttribute);
					documentAttributes.put(oldId, documentAttribute);
				});
			}

			// Importando as estruturas
			content = files.json(Structure.class);
			List<Structure> structuresList = this.reader.fromJson(content, new TypeToken<List<Structure>>() {}.getType());
			if (!GeneralUtils.isEmpty(structuresList)) {
				structuresList.forEach((structure) -> {
					final Long oldId = structure.getId();
					structure.setId(null);
					structure.setCompany(company);
					session.persist(structure);
					structures.put(oldId, structure);
				});
			}

			// Importando os níveis de estruturas
			content = files.json(StructureLevel.class);
			List<StructureLevel> structureLevelsList = this.reader.fromJson(content, new TypeToken<List<StructureLevel>>() {}.getType());
			if (!GeneralUtils.isEmpty(structureLevelsList)) {
				structureLevelsList.forEach((structureLevel) -> {
					final Long oldId = structureLevel.getId();
					structureLevel.setId(null);
					structureLevel.setStructure(structures.get(structureLevel.getExportStructureId()));
					session.persist(structureLevel);
					structureLevels.put(oldId, structureLevel);
				});
			}

			// Importando os atributos
			content = files.json(Attribute.class);
			List<Attribute> attributesList = this.reader.fromJson(content, new TypeToken<List<Attribute>>() {}.getType());
			if (!GeneralUtils.isEmpty(attributesList)) {
				attributesList.forEach((attribute) -> {
					final Long oldId = attribute.getId();
					attribute.setId(null);
					attribute.setLevel(structureLevels.get(attribute.getExportStructureLevelId()));
					session.persist(attribute);
					attributes.put(oldId, attribute);
				});
			}

			// Importando os planos
			content = files.json(Plan.class);
			List<Plan> plansList = this.reader.fromJson(content, new TypeToken<List<Plan>>() {}.getType());
			if (!GeneralUtils.isEmpty(plansList)) {
				plansList.forEach((plan) -> {
					final Long oldId = plan.getId();
					plan.setId(null);
					plan.setParent(plansMacro.get(plan.getExportPlanMacroId()));
					plan.setStructure(structures.get(plan.getExportStructureId()));
					session.persist(plan);
					plans.put(oldId, plan);
				});
			}
			// O campo "plano de metas" guarda o id do plano, que aqui é outro.
			for (final DocumentAttribute attribute : documentAttributes.values()) {
				if (SelectPlan.class.getCanonicalName().equals(attribute.getType())) {
					final Plan plan = isId(attribute.getValue()) ? plans.get(Long.valueOf(attribute.getValue())) : null;
					attribute.setValue(plan == null ? null : plan.getId().toString());
					attribute.setValueAsNumber(plan == null ? null : plan.getId().doubleValue());
				}
			}

			// Importando os detalhes dos planos
			content = files.json(PlanDetailed.class);
			List<PlanDetailed> plansDetailedList = this.reader.fromJson(content, new TypeToken<List<PlanDetailed>>() {}.getType());
			if (!GeneralUtils.isEmpty(plansDetailedList)) {
				plansDetailedList.forEach((planDetailed) -> {
					planDetailed.setId(null);
					planDetailed.setPlan(plans.get(planDetailed.getExportPlanId()));
					session.persist(planDetailed);
				});
			}

			// Importando as instâncias de nível de estrutura
			content = files.json(StructureLevelInstance.class);
			List<StructureLevelInstance> structureLevelInstancesList = this.reader.fromJson(content, new TypeToken<List<StructureLevelInstance>>() {}.getType());
			if (!GeneralUtils.isEmpty(structureLevelInstancesList)) {
				structureLevelInstancesList.forEach((levelInstance) -> {
					final Long oldId = levelInstance.getId();
					levelInstance.setId(null);
					levelInstance.setLevel(structureLevels.get(levelInstance.getExportLevelId()));
					levelInstance.setPlan(plans.get(levelInstance.getExportPlanId()));
					
					if(levelInstance.getParent() != null) {
						StructureLevelInstance sli = structureLevelInstances.get(levelInstance.getParent());
						levelInstance.setParent(sli.getId());
					}
						
					session.persist(levelInstance);
					structureLevelInstances.put(oldId, levelInstance);
				});
			}

			// Importando os detalhes das instâncias de nível de estrutura
			content = files.json(StructureLevelInstanceDetailed.class);
			List<StructureLevelInstanceDetailed> structureLevelInstancesDetailedList = this.reader.fromJson(content, new TypeToken<List<StructureLevelInstanceDetailed>>() {}.getType());
			if (!GeneralUtils.isEmpty(structureLevelInstancesDetailedList)) {
				structureLevelInstancesDetailedList.forEach((levelInstanceDetailed) -> {
					levelInstanceDetailed.setId(null);
					levelInstanceDetailed.setLevelInstance(structureLevelInstances.get(levelInstanceDetailed.getExportStructureLevelInstanceId()));
					session.persist(levelInstanceDetailed);
				});
			}

			// Importando o histórico das instâncias de nível de estrutura
			content = files.json(LevelInstanceHistory.class);
			List<LevelInstanceHistory> levelInstancesHistoryList = this.reader.fromJson(content, new TypeToken<List<LevelInstanceHistory>>() {}.getType());
			if (!GeneralUtils.isEmpty(levelInstancesHistoryList)) {
				levelInstancesHistoryList.forEach((levelInstanceHistory) -> {
					levelInstanceHistory.setId(null);
					levelInstanceHistory.setLevelInstance(structureLevelInstances.get(levelInstanceHistory.getExportStructureLevelInstanceId()));
					session.persist(levelInstanceHistory);
				});
			}

			// Importando os planos de ação
			content = files.json(ActionPlan.class);
			List<ActionPlan> actionPlansList = this.reader.fromJson(content, new TypeToken<List<ActionPlan>>() {}.getType());
			if (!GeneralUtils.isEmpty(actionPlansList)) {
				actionPlansList.forEach((actionPlan) -> {
					actionPlan.setId(null);
					actionPlan.setLevelInstance(structureLevelInstances.get(actionPlan.getExportStructureLevelInstanceId()));
					session.persist(actionPlan);
				});
			}

			// Importando os indicadores agregados
			content = files.json(AggregateIndicator.class);
			List<AggregateIndicator> aggregateIndicatorsList = this.reader.fromJson(content, new TypeToken<List<AggregateIndicator>>() {}.getType());
			if (!GeneralUtils.isEmpty(aggregateIndicatorsList)) {
				aggregateIndicatorsList.forEach((aggregateIndicator) -> {
					aggregateIndicator.setId(null);
					aggregateIndicator.setAggregate(structureLevelInstances.get(aggregateIndicator.getExportAggregateId()));
					aggregateIndicator.setIndicator(structureLevelInstances.get(aggregateIndicator.getExportIndicatorId()));
					session.persist(aggregateIndicator);
				});
			}

			// Importando os anexos
			content = files.json(Attachment.class);
			List<Attachment> attachmentsList = this.reader.fromJson(content, new TypeToken<List<Attachment>>() {}.getType());
			if (!GeneralUtils.isEmpty(attachmentsList)) {
				attachmentsList.forEach((attachment) -> {
					if (!this.hasFile(attachment)) {
						LOGGER.warnf("O anexo %s não foi importado: o arquivo dele não está nesta instituição.",
								attachment.getName());
						return;
					}
					attachment.setId(null);
					attachment.setLevelInstance(structureLevelInstances.get(attachment.getExportStructureLevelInstanceId()));
					final String authorEmail = attachment.getExportAuthorMail();
					final User author = this.memberByEmail(authorEmail);
					attachment.setAuthor(author);
					if (author == null) {
						LOGGER.warnf("Ignoring unexistent attachment author: %s", authorEmail);
					}
					session.persist(attachment);
				});
			}
	
			// Importando os orçamentos
			content = files.json(Budget.class);
			List<Budget> budgetsList = this.reader.fromJson(content, new TypeToken<List<Budget>>() {}.getType());
			if (!GeneralUtils.isEmpty(budgetsList)) {
				budgetsList.forEach((budget) -> {
					if (!structureLevelInstances.containsKey(budget.getExportStructureLevelInstanceId())) {
						// As versões anteriores exportavam os orçamentos de todos os planos quando os escolhidos não tinham metas.
						LOGGER.warnf("O orçamento \"%s\" não foi importado, porque o nível dele não está no arquivo.", budget.getName());
						return;
					}
					budget.setId(null);
					budget.setBudgetElement(budgetElements.get(budget.getExportBudgetElementId()));
					budget.setSubAction(budget.getBudgetElement().getSubAction());
					budget.setLevelInstance(structureLevelInstances.get(budget.getExportStructureLevelInstanceId()));
					session.persist(budget);
				});
			}

			// O saldo do arquivo conta os orçamentos de todos os planos da origem, e não só os importados.
			budgetElements.values().stream().distinct().sorted(Comparator.comparing(BudgetElement::getId))
					.forEach(element -> BudgetBS.settle(session, element));

			// Importando as instâncias de atributos
			content = files.json(AttributeInstance.class);
			List<AttributeInstance> attributeInstancesList = this.reader.fromJson(content, new TypeToken<List<AttributeInstance>>() {}.getType());
			if (!GeneralUtils.isEmpty(attributeInstancesList)) {
				attributeInstancesList.forEach((attributeInstance) -> {
					attributeInstance.setId(null);
					attributeInstance.setAttribute(attributes.get(attributeInstance.getExportAttributeId()));
					attributeInstance.setLevelInstance(structureLevelInstances.get(attributeInstance.getExportStructureLevelInstanceId()));
					if (isResponsible(attributeInstance.getAttribute().getType()) && !GeneralUtils.isEmpty(attributeInstance.getValue())) {
						final User user = responsibles.find(attributeInstance.getValue(), attributeInstance.getExportResponsibleMail());
						if (user == null) {
							return;
						}
						attributeInstance.setValue(user.getId().toString());
						attributeInstance.setValueAsNumber(null);
					}
					attributeInstance.setValueAsNumber(Percentage.upgrade(attributeInstance.getAttribute().getType(),
							attributeInstance.getValue(), attributeInstance.getValueAsNumber()));
					session.persist(attributeInstance);
				});
			}

			// Importando os cronogramas
			content = files.json(Schedule.class);
			List<Schedule> schedulesList = this.reader.fromJson(content, new TypeToken<List<Schedule>>() {}.getType());
			if (!GeneralUtils.isEmpty(schedulesList)) {
				schedulesList.forEach((schedule) -> {
					final Long oldId = schedule.getId();
					schedule.setId(null);
					if (schedule.isDocument()) {
						schedule.setAttributeId(documentAttributes.get(schedule.getAttributeId()).getId());
					} else {
						schedule.setAttributeId(attributes.get(schedule.getAttributeId()).getId());
					}
					session.persist(schedule);
					schedules.put(oldId, schedule);
				});
			}

			// Importando as instâncias de cronogramas
			content = files.json(ScheduleInstance.class);
			List<ScheduleInstance> scheduleInstancesList = this.reader.fromJson(content, new TypeToken<List<ScheduleInstance>>() {}.getType());
			if (!GeneralUtils.isEmpty(scheduleInstancesList)) {
				scheduleInstancesList.forEach((scheduleInstance) -> {
					final Long oldId = scheduleInstance.getId();
					scheduleInstance.setId(null);
					scheduleInstance.setSchedule(schedules.get(scheduleInstance.getExportScheduleId()));
					scheduleInstance.setLevelInstanceId(copyOf(scheduleInstance.getLevelInstanceId(), structureLevelInstances));
					session.persist(scheduleInstance);
					scheduleInstances.put(oldId, scheduleInstance);
				});
			}

			// Importando as estruturas de cronogramas
			content = files.json(ScheduleStructure.class);
			List<ScheduleStructure> scheduleStructuresList = this.reader.fromJson(content, new TypeToken<List<ScheduleStructure>>() {}.getType());
			if (!GeneralUtils.isEmpty(scheduleStructuresList)) {
				scheduleStructuresList.forEach((scheduleStructure) -> {
					final Long oldId = scheduleStructure.getId();
					scheduleStructure.setId(null);
					scheduleStructure.setSchedule(schedules.get(scheduleStructure.getExportScheduleId()));
					session.persist(scheduleStructure);
					scheduleStructures.put(oldId, scheduleStructure);
				});
			}

			// Importando os valores de cronogramas
			content = files.json(ScheduleValues.class);
			List<ScheduleValues> scheduleValuesList = this.reader.fromJson(content, new TypeToken<List<ScheduleValues>>() {}.getType());
			if (!GeneralUtils.isEmpty(scheduleValuesList)) {
				scheduleValuesList.forEach((scheduleValue) -> {
					scheduleValue.setId(null);
					scheduleValue.setScheduleInstance(scheduleInstances.get(scheduleValue.getExportScheduleInstanceId()));
					scheduleValue.setScheduleStructure(scheduleStructures.get(scheduleValue.getExportScheduleStructureId()));
					if (scheduleValue.getScheduleStructure() != null && isResponsible(scheduleValue.getScheduleStructure().getType())) {
						final User user = responsibles.find(scheduleValue.getValue(), scheduleValue.getExportResponsibleMail());
						scheduleValue.setValue(user == null ? "" : user.getId().toString());
						scheduleValue.setValueAsNumber(null);
					}
					session.persist(scheduleValue);
				});
			}

			// Importando as tabelas
			content = files.json(TableFields.class);
			List<TableFields> tableFieldsList = this.reader.fromJson(content, new TypeToken<List<TableFields>>() {}.getType());
			if (!GeneralUtils.isEmpty(tableFieldsList)) {
				tableFieldsList.forEach((tableField) -> {
					final Long oldId = tableField.getId();
					tableField.setId(null);
					if (tableField.isDocument()) {
						tableField.setAttributeId(documentAttributes.get(tableField.getAttributeId()).getId());
					} else {
						tableField.setAttributeId(attributes.get(tableField.getAttributeId()).getId());
					}
					session.persist(tableField);
					tableFields.put(oldId, tableField);
				});
			}

			// Importando as instâncias de tabelas
			content = files.json(TableInstance.class);
			List<TableInstance> tableInstancesList = this.reader.fromJson(content, new TypeToken<List<TableInstance>>() {}.getType());
			if (!GeneralUtils.isEmpty(tableInstancesList)) {
				tableInstancesList.forEach((tableInstance) -> {
					final Long oldId = tableInstance.getId();
					tableInstance.setId(null);
					tableInstance.setTableFields(tableFields.get(tableInstance.getExportTableFieldsId()));
					tableInstance.setLevelInstanceId(copyOf(tableInstance.getLevelInstanceId(), structureLevelInstances));
					session.persist(tableInstance);
					tableInstances.put(oldId, tableInstance);
				});
			}

			// Importando as estruturas de tabelas
			content = files.json(TableStructure.class);
			List<TableStructure> tableStructuresList = this.reader.fromJson(content, new TypeToken<List<TableStructure>>() {}.getType());
			if (!GeneralUtils.isEmpty(tableStructuresList)) {
				tableStructuresList.forEach((tableStructure) -> {
					final Long oldId = tableStructure.getId();
					tableStructure.setId(null);
					tableStructure.setTableFields(tableFields.get(tableStructure.getExportTableFieldsId()));
					session.persist(tableStructure);
					tableStructures.put(oldId, tableStructure);
				});
			}

			// Importando os campos de opções, que podem pertencer a uma coluna de tabela
			content = files.json(OptionsField.class);
			List<OptionsField> optionsFieldsList = this.reader.fromJson(content, new TypeToken<List<OptionsField>>() {}.getType());
			if (!GeneralUtils.isEmpty(optionsFieldsList)) {
				optionsFieldsList.forEach((optionsField) -> {
					optionsField.setId(null);
					if (optionsField.isDocument()) {
						optionsField.setAttributeId(documentAttributes.get(optionsField.getAttributeId()).getId());
					} else {
						optionsField.setAttributeId(attributes.get(optionsField.getAttributeId()).getId());
					}
					if (optionsField.getColumnId() != null) {
						final TableStructure column = tableStructures.get(optionsField.getColumnId());
						if (column == null) {
							return; // a coluna já não existia na origem
						}
						optionsField.setColumnId(column.getId());
					}
					session.persist(optionsField);
				});
			}

			// Importando os valores de tabelas
			content = files.json(TableValues.class);
			List<TableValues> tableValuesList = this.reader.fromJson(content, new TypeToken<List<TableValues>>() {}.getType());
			if (!GeneralUtils.isEmpty(tableValuesList)) {
				tableValuesList.forEach((tableValue) -> {
					tableValue.setId(null);
					tableValue.setTableInstance(tableInstances.get(tableValue.getExportTableInstanceId()));
					tableValue.setTableStructure(tableStructures.get(tableValue.getExportTableStructureId()));
					if (tableValue.getTableStructure() != null && isResponsible(tableValue.getTableStructure().getType())) {
						final User user = responsibles.find(tableValue.getValue(), tableValue.getExportResponsibleMail());
						tableValue.setValue(user == null ? "" : user.getId().toString());
						tableValue.setValueAsNumber(null);
					}
					session.persist(tableValue);
				});
			}

		});
	}

	/**
	 * Adiciona arquivo no zip
	 * 
	 * @param ZipOutputStream arquivo zip
	 * 
	 * @param className       nome da classe
	 * 
	 * @param content         json a ser salvo
	 * 
	 * @throws IOException
	 *
	 */
	private void zipAdd(ZipOutputStream zos, String className, String content) throws IOException {
		LOGGER.infof("Writing JSON for %s...", className);
		ZipEntry entry = new ZipEntry(String.format("%s.json", className));
		zos.putNextEntry(entry);
		zos.write(content.getBytes("UTF-8"));
		zos.closeEntry();
	}

	/**
	 * O arquivo só traz os campos simples de cada registro. As associações são refeitas
	 * aqui, porque um arquivo adulterado poderia apontar para registros de outra instituição.
	 */
	private static class WithoutAssociations implements ExclusionStrategy {
		@Override
		public boolean shouldSkipField(FieldAttributes field) {
			return field.getAnnotation(ManyToOne.class) != null || field.getAnnotation(OneToOne.class) != null
					|| field.getAnnotation(OneToMany.class) != null || field.getAnnotation(ManyToMany.class) != null;
		}

		@Override
		public boolean shouldSkipClass(Class<?> type) {
			return false;
		}
	}

	/**
	 * O arquivo exportado só tem o link dos anexos. Em outra instituição ou instalação, o mesmo
	 * link não existe ou leva a um arquivo diferente. Os links das versões anteriores apontavam para
	 * a pasta pública e não valem mais: aceitá-los permitiria citar o arquivo de outra instituição.
	 */
	private boolean hasFile(Attachment attachment) {
		final Archive archive = this.archiveBS.retrieveByLink(attachment.getFileLink());
		return archive != null && archive.getName().equals(attachment.getName());
	}

	/** Os registros importados só podem apontar para quem participa da instituição de destino. */
	private static boolean isId(String value) {
		return value != null && value.matches("\\d{1,18}");
	}

	/** As linhas de versões anteriores não têm nível e valem em todos. */
	private static boolean isOfAnotherLevel(Long levelId, Set<Long> exported) {
		return levelId != null && !exported.contains(levelId);
	}

	private static Long copyOf(Long levelId, Map<Long, StructureLevelInstance> levels) {
		return levels.containsKey(levelId) ? levels.get(levelId).getId() : null;
	}

	private static boolean isResponsible(String type) {
		return ResponsibleField.class.getCanonicalName().equals(type);
	}

	/** @return o e-mail da pessoa com este id, se ela participar da instituição */
	private String emailOf(String id) {
		final User user = isId(id) ? this.userBS.existsByUser(Long.valueOf(id)) : null;
		return user == null ? null : user.getEmail();
	}

	/** Acha na instituição de destino as pessoas que o arquivo identifica pelo id do sistema de origem. */
	private class Responsibles {
		private final Map<String, String> emailsByOldId = new HashMap<>();
		private final Set<String> missing = new HashSet<>();

		/**
		 * Os arquivos das versões anteriores só trazem um e-mail por nível. Ele também identifica a pessoa
		 * nos outros campos, a não ser que o nível tenha mais de uma: não há como saber de quem ele é.
		 */
		Responsibles(BackupArchive files) {
			final Map<Long, String> types = new HashMap<>();
			this.read(files, Attribute.class, new TypeToken<List<Attribute>>() {})
					.forEach(attribute -> types.put(attribute.getId(), attribute.getType()));
			final Map<Long, Set<String>> idsByLevel = new HashMap<>();
			for (AttributeInstance instance : this.read(files, AttributeInstance.class, new TypeToken<List<AttributeInstance>>() {})) {
				if (!isResponsible(types.get(instance.getExportAttributeId())) || GeneralUtils.isEmpty(instance.getValue())) {
					continue;
				}
				idsByLevel.computeIfAbsent(instance.getExportStructureLevelInstanceId(), id -> new HashSet<>()).add(instance.getValue());
				if (instance.getExportResponsibleMail() != null) {
					this.emailsByOldId.put(instance.getValue(), instance.getExportResponsibleMail());
				}
			}
			for (StructureLevelInstance level : this.read(files, StructureLevelInstance.class,
					new TypeToken<List<StructureLevelInstance>>() {})) {
				final Set<String> ids = idsByLevel.getOrDefault(level.getId(), Collections.emptySet());
				if (ids.size() == 1 && level.getExportResponsibleMail() != null) {
					this.emailsByOldId.putIfAbsent(ids.iterator().next(), level.getExportResponsibleMail());
				}
			}
		}

		private <E> List<E> read(BackupArchive files, Class<E> entity, TypeToken<List<E>> type) {
			final List<E> records = BackupAndRestoreHelper.this.reader.fromJson(files.preview(entity), type.getType());
			return records == null ? Collections.emptyList() : records;
		}

		/** @return null se a pessoa não participar da instituição: aqui, o id seria de outra */
		User find(String oldId, String exportedEmail) {
			if (GeneralUtils.isEmpty(oldId)) {
				return null;
			}
			final String email = exportedEmail != null ? exportedEmail : this.emailsByOldId.get(oldId);
			final User user = BackupAndRestoreHelper.this.memberByEmail(email);
			final String name = email == null ? "id " + oldId + " no sistema de origem" : email;
			if (user == null && this.missing.add(name)) {
				LOGGER.warnf("Responsável não encontrado nesta instituição: %s", name);
			}
			return user;
		}
	}

	private User memberByEmail(String email) {
		User user = email == null ? null : this.userBS.existsByEmail(email);
		return user == null ? null : this.userBS.existsByUser(user.getId());
	}
}
