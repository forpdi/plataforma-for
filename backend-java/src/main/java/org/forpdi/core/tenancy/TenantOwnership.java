package org.forpdi.core.tenancy;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import org.forpdi.core.company.Company;
import org.forpdi.core.company.CompanyDomain;
import org.forpdi.core.company.CompanyMessage;
import org.forpdi.core.company.CompanyUser;
import org.forpdi.core.notification.MessageHistory;
import org.forpdi.core.notification.Notification;
import org.forpdi.core.user.User;
import org.forpdi.core.user.UserRecoverRequest;
import org.forpdi.core.user.auth.UserAccessToken;
import org.forpdi.core.user.authz.Role;
import org.forpdi.core.user.authz.RolePermission;
import org.forpdi.core.user.authz.UserPermission;
import org.forpdi.dashboard.manager.LevelInstanceHistory;
import org.forpdi.planning.attribute.AggregateIndicator;
import org.forpdi.planning.attribute.Attribute;
import org.forpdi.planning.attribute.AttributeInstance;
import org.forpdi.planning.document.Document;
import org.forpdi.planning.document.DocumentAttribute;
import org.forpdi.planning.document.DocumentSection;
import org.forpdi.planning.fields.OptionsField;
import org.forpdi.planning.fields.actionplan.ActionPlan;
import org.forpdi.planning.fields.attachment.Attachment;
import org.forpdi.planning.fields.budget.Budget;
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
import org.forpdi.planning.plan.PlanDetailed;
import org.forpdi.planning.plan.PlanMacro;
import org.forpdi.planning.structure.FavoriteLevelInstance;
import org.forpdi.planning.structure.Structure;
import org.forpdi.planning.structure.StructureLevel;
import org.forpdi.planning.structure.StructureLevelInstance;
import org.forpdi.planning.structure.StructureLevelInstanceDetailed;
import org.forpdi.system.Archive;
import org.forrisco.core.item.FieldItem;
import org.forrisco.core.item.FieldSubItem;
import org.forrisco.core.item.Item;
import org.forrisco.core.item.PlanRiskItem;
import org.forrisco.core.item.PlanRiskItemField;
import org.forrisco.core.item.PlanRiskSubItem;
import org.forrisco.core.item.PlanRiskSubItemField;
import org.forrisco.core.item.SubItem;
import org.forrisco.core.plan.PlanRisk;
import org.forrisco.core.policy.Policy;
import org.forrisco.core.process.Process;
import org.forrisco.core.process.ProcessUnit;
import org.forrisco.core.unit.Unit;
import org.forrisco.risk.Contingency;
import org.forrisco.risk.Incident;
import org.forrisco.risk.Monitor;
import org.forrisco.risk.MonitorHistory;
import org.forrisco.risk.PreventiveAction;
import org.forrisco.risk.Risk;
import org.forrisco.risk.RiskHistory;
import org.forrisco.risk.RiskLevel;
import org.forrisco.risk.RiskTipology;
import org.forrisco.risk.objective.RiskActivity;
import org.forrisco.risk.objective.RiskProcess;
import org.forrisco.risk.objective.RiskStrategy;
import org.hibernate.Hibernate;

/**
 * Diz a qual instituição pertence cada entidade, subindo pelas associações até a
 * {@link Company}. Toda entidade nova precisa ser registrada aqui; um teste
 * confere se alguma ficou de fora.
 */
public final class TenantOwnership {

	/** Busca um registro pelo id, para as entidades que guardam apenas o número do dono. */
	interface Lookup {
		Object find(Class<?> type, Long id);
	}

	/** Entidades sem dono: o acesso a elas é controlado nos endpoints. */
	static final Set<Class<?>> SHARED = Collections.unmodifiableSet(new HashSet<Class<?>>(Arrays.<Class<?>>asList(
			Company.class, CompanyDomain.class, User.class, UserRecoverRequest.class, UserAccessToken.class, Role.class, RolePermission.class)));

	private static final Map<Class<?>, Function<Object, Object>> OWNERS = new HashMap<>();

	static {
		owner(CompanyMessage.class, CompanyMessage::getCompany);
		owner(CompanyUser.class, CompanyUser::getCompany);
		owner(MessageHistory.class, MessageHistory::getCompany);
		owner(Notification.class, Notification::getCompany);
		owner(UserPermission.class, UserPermission::getCompany);
		owner(Archive.class, Archive::getCompany);
		owner(PlanMacro.class, PlanMacro::getCompany);
		owner(Plan.class, Plan::getParent);
		owner(PlanDetailed.class, PlanDetailed::getPlan);
		owner(Structure.class, Structure::getCompany);
		owner(StructureLevel.class, StructureLevel::getStructure);
		owner(StructureLevelInstance.class, StructureLevelInstance::getPlan);
		owner(StructureLevelInstanceDetailed.class, StructureLevelInstanceDetailed::getLevelInstance);
		owner(FavoriteLevelInstance.class, FavoriteLevelInstance::getCompanyUser);
		owner(Attribute.class, Attribute::getLevel);
		owner(AttributeInstance.class, AttributeInstance::getLevelInstance);
		owner(AggregateIndicator.class, AggregateIndicator::getIndicator);
		owner(LevelInstanceHistory.class, LevelInstanceHistory::getLevelInstance);
		owner(BudgetElement.class, BudgetElement::getCompany);
		owner(Budget.class, Budget::getLevelInstance);
		owner(ActionPlan.class, ActionPlan::getLevelInstance);
		owner(Attachment.class, Attachment::getLevelInstance);
		owner(ScheduleStructure.class, ScheduleStructure::getSchedule);
		owner(ScheduleInstance.class, ScheduleInstance::getSchedule);
		owner(ScheduleValues.class, ScheduleValues::getScheduleInstance);
		owner(TableStructure.class, TableStructure::getTableFields);
		owner(TableInstance.class, TableInstance::getTableFields);
		owner(TableValues.class, TableValues::getTableInstance);
		owner(Document.class, Document::getPlan);
		owner(DocumentSection.class, DocumentSection::getDocument);
		owner(DocumentAttribute.class, DocumentAttribute::getSection);
		owner(Policy.class, Policy::getCompany);
		owner(PlanRisk.class, PlanRisk::getPolicy);
		owner(Unit.class, Unit::getPlanRisk);
		owner(Item.class, Item::getPolicy);
		owner(SubItem.class, SubItem::getItem);
		owner(FieldItem.class, FieldItem::getItem);
		owner(FieldSubItem.class, FieldSubItem::getSubitem);
		owner(PlanRiskItem.class, PlanRiskItem::getPlanRisk);
		owner(PlanRiskItemField.class, PlanRiskItemField::getPlanRiskItem);
		owner(PlanRiskSubItem.class, PlanRiskSubItem::getPlanRiskItem);
		owner(PlanRiskSubItemField.class, PlanRiskSubItemField::getPlanRiskSubItem);
		owner(Risk.class, Risk::getUnit);
		owner(RiskLevel.class, RiskLevel::getPolicy);
		owner(RiskHistory.class, RiskHistory::getUnit);
		owner(MonitorHistory.class, MonitorHistory::getUnit);
		owner(Contingency.class, Contingency::getRisk);
		owner(Incident.class, Incident::getRisk);
		owner(Monitor.class, Monitor::getRisk);
		owner(PreventiveAction.class, PreventiveAction::getRisk);
		owner(RiskActivity.class, RiskActivity::getRisk);
		owner(RiskProcess.class, RiskProcess::getRisk);
		owner(RiskStrategy.class, RiskStrategy::getRisk);
		owner(RiskTipology.class, RiskTipology::getCompany);
		// Registros antigos podem não ter a instituição ou o processo preenchidos.
		owner(Process.class, process -> process.getCompany() != null ? process.getCompany() : process.getUnitCreator());
		owner(ProcessUnit.class, link -> link.getProcess() != null ? link.getProcess() : link.getUnit());
	}

	private TenantOwnership() {
	}

	@SuppressWarnings("unchecked")
	private static <E> void owner(Class<E> type, Function<E, Object> parent) {
		OWNERS.put(type, entity -> parent.apply((E) entity));
	}

	/** Indica se a entidade pertence a uma instituição. */
	static boolean isOwned(Class<?> type) {
		return OWNERS.containsKey(type) || isOwnedByAttribute(type);
	}

	/** Estas entidades apontam para o atributo por número, sem associação. */
	static boolean isOwnedByAttribute(Class<?> type) {
		return type == Schedule.class || type == TableFields.class || type == OptionsField.class;
	}

	/**
	 * @param lookup busca usada quando o dono é guardado só pelo id, ou null para não consultar o banco
	 * @return o id da instituição dona, ou null se não for possível determinar
	 */
	static Long companyOf(Object entity, Lookup lookup) {
		Object current = entity;
		while (current != null) {
			Class<?> type = Hibernate.getClass(current);
			if (type == Company.class) {
				return ((Company) current).getId();
			}
			if (isOwnedByAttribute(type)) {
				current = lookup == null ? null : attributeOf(current, lookup);
			} else {
				Function<Object, Object> parent = OWNERS.get(type);
				current = parent == null ? null : parent.apply(current);
			}
		}
		return null;
	}

	private static Object attributeOf(Object field, Lookup lookup) {
		if (field instanceof Schedule) {
			return attribute(lookup, ((Schedule) field).isDocument(), ((Schedule) field).getAttributeId());
		}
		if (field instanceof TableFields) {
			return attribute(lookup, ((TableFields) field).isDocument(), ((TableFields) field).getAttributeId());
		}
		return attribute(lookup, ((OptionsField) field).isDocument(), ((OptionsField) field).getAttributeId());
	}

	private static Object attribute(Lookup lookup, boolean document, Long id) {
		return lookup.find(document ? DocumentAttribute.class : Attribute.class, id);
	}
}
