package org.forpdi.system.factory;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import org.forpdi.core.company.Company;
import org.forpdi.planning.attribute.Attribute;
import org.forpdi.planning.attribute.AttributeInstance;
import org.forpdi.planning.fields.OptionsField;
import org.forpdi.planning.fields.schedule.Schedule;
import org.forpdi.planning.fields.schedule.ScheduleInstance;
import org.forpdi.planning.fields.schedule.ScheduleStructure;
import org.forpdi.planning.fields.schedule.ScheduleValues;
import org.forpdi.planning.fields.table.TableFields;
import org.forpdi.planning.fields.table.TableInstance;
import org.forpdi.planning.fields.table.TableStructure;
import org.forpdi.planning.fields.table.TableValues;
import org.forpdi.planning.plan.Plan;
import org.forpdi.planning.structure.Structure;
import org.forpdi.planning.structure.StructureLevel;
import org.forpdi.planning.structure.StructureLevelInstance;
import org.hibernate.Criteria;
import org.hibernate.Hibernate;
import org.hibernate.Session;
import org.hibernate.criterion.Criterion;
import org.hibernate.criterion.Projections;
import org.hibernate.criterion.Restrictions;
import org.hibernate.engine.spi.SharedSessionContractImplementor;
import org.hibernate.metadata.ClassMetadata;
import org.jboss.logging.Logger;

import br.com.caelum.vraptor.boilerplate.HibernateDAO;
import br.com.caelum.vraptor.boilerplate.SimpleLogicalDeletableEntity;

/**
 * As versões anteriores aceitavam um plano de metas com a estrutura de outra instituição, e a tela enviava a
 * de número 1 quando só havia uma para escolher. Com o isolamento, esses planos não abririam. Por isso, cada
 * instituição passa a ter a própria cópia da estrutura que usava.
 */
class SharedStructures {

	private static final Logger LOG = Logger.getLogger(SharedStructures.class);

	private final HibernateDAO dao;

	SharedStructures(HibernateDAO dao) {
		this.dao = dao;
	}

	void separate() {
		List<?> uses = this.dao.newCriteria(Plan.class).createAlias("parent", "macro").createAlias("structure", "structure")
				.add(Restrictions.or(Restrictions.isNull("structure.company"), Restrictions.neProperty("macro.company", "structure.company")))
				.setProjection(Projections.distinct(Projections.projectionList().add(Projections.property("structure.id"))
						.add(Projections.property("macro.company.id"))))
				.list();
		for (Object use : uses) {
			Long structure = (Long) ((Object[]) use)[0];
			Long company = (Long) ((Object[]) use)[1];
			try {
				this.dao.execute(session -> {
					try {
						new Separation(session).run(structure, company);
					} catch (RuntimeException ex) {
						session.getTransaction().rollback(); // o DAO base deixaria a transação aberta
						session.clear();
						throw ex;
					}
				});
			} catch (RuntimeException ex) {
				LOG.errorf(ex, "A instituição %s usa a estrutura %s, de outra, e não foi possível criar uma cópia. Os planos de"
						+ " metas dela com essa estrutura não abrirão até que isso seja resolvido.", company, structure);
			}
		}
	}

	/** Uma transação: ou a instituição passa toda para a cópia, ou nada muda. */
	private static final class Separation {

		private final Session session;

		Separation(Session session) {
			this.session = session;
		}

		void run(Long structureId, Long companyId) {
			Structure source = this.session.get(Structure.class, structureId);
			Company company = this.session.get(Company.class, companyId);
			Structure structure = this.copyOf(source);
			structure.setCompany(company);
			this.session.save(structure);
			Map<Long, StructureLevel> levels = this.copyAll(StructureLevel.class, Restrictions.eq("structure", source),
					level -> level.setStructure(structure));
			Map<Long, Attribute> attributes = this.copyAll(Attribute.class, in("level.id", levels),
					attribute -> attribute.setLevel(levels.get(attribute.getLevel().getId())));
			int rows = this.copySchedules(attributes) + this.copyTables(attributes);
			int plans = this.repoint(source, company, structure, levels, attributes);
			LOG.warnf("A estrutura %s (%s) era usada por mais de uma instituição. A instituição %s (%s) passou a ter a própria"
					+ " cópia, de número %s, em %s planos de metas.%s", source.getId(), source.getName(), company.getId(), company.getName(),
					structure.getId(), plans, rows == 0 ? "" : " As linhas dos cronogramas e das tabelas da estrutura também foram copiadas:"
					+ " confira se alguma é da outra instituição.");
		}

		private int repoint(Structure source, Company company, Structure structure, Map<Long, StructureLevel> levels,
				Map<Long, Attribute> attributes) {
			List<?> plans = this.session.createCriteria(Plan.class).createAlias("parent", "macro").add(Restrictions.eq("structure", source))
					.add(Restrictions.eq("macro.company", company)).setProjection(Projections.id()).list();
			this.session.flush();
			attributes.forEach((id, copy) -> this.session
					.createQuery("update " + AttributeInstance.TABLE + " set attribute = :copy where attribute.id = :id and levelInstance.id in"
							+ " (select level.id from " + StructureLevelInstance.TABLE + " level where level.plan.id in (:plans))")
					.setParameter("copy", copy).setParameter("id", id).setParameterList("plans", plans).executeUpdate());
			levels.forEach((id, copy) -> this.session
					.createQuery("update " + StructureLevelInstance.TABLE + " set level = :copy where level.id = :id and plan.id in (:plans)")
					.setParameter("copy", copy).setParameter("id", id).setParameterList("plans", plans).executeUpdate());
			this.session.createQuery("update " + Plan.TABLE + " set structure = :copy where id in (:plans)")
					.setParameter("copy", structure).setParameterList("plans", plans).executeUpdate();
			this.session.clear(); // os registros já lidos ainda apontam para a estrutura anterior
			return plans.size();
		}

		private int copySchedules(Map<Long, Attribute> attributes) {
			Map<Long, Schedule> schedules = this.copyAll(Schedule.class, ofAttributes(attributes), schedule ->
					schedule.setAttributeId(attributes.get(schedule.getAttributeId()).getId()));
			Map<Long, ScheduleStructure> columns = this.copyAll(ScheduleStructure.class, in("schedule.id", schedules),
					column -> column.setSchedule(schedules.get(column.getSchedule().getId())));
			Map<Long, ScheduleInstance> rows = this.copyAll(ScheduleInstance.class, in("schedule.id", schedules),
					row -> row.setSchedule(schedules.get(row.getSchedule().getId())));
			this.copyAll(ScheduleValues.class, in("scheduleInstance.id", rows), value -> {
				value.setScheduleInstance(rows.get(value.getScheduleInstance().getId()));
				value.setScheduleStructure(columns.get(value.getScheduleStructure().getId()));
			});
			return rows.size();
		}

		private int copyTables(Map<Long, Attribute> attributes) {
			Map<Long, TableFields> tables = this.copyAll(TableFields.class, ofAttributes(attributes), table ->
					table.setAttributeId(attributes.get(table.getAttributeId()).getId()));
			Map<Long, TableStructure> columns = this.copyAll(TableStructure.class, in("tableFields.id", tables),
					column -> column.setTableFields(tables.get(column.getTableFields().getId())));
			Map<Long, TableInstance> rows = this.copyAll(TableInstance.class, in("tableFields.id", tables),
					row -> row.setTableFields(tables.get(row.getTableFields().getId())));
			this.copyAll(TableValues.class, in("tableInstance.id", rows), value -> {
				value.setTableInstance(rows.get(value.getTableInstance().getId()));
				value.setTableStructure(columns.get(value.getTableStructure().getId()));
			});
			this.copyAll(OptionsField.class, ofAttributes(attributes), option -> {
				option.setAttributeId(attributes.get(option.getAttributeId()).getId());
				if (option.getColumnId() != null && columns.containsKey(option.getColumnId())) {
					option.setColumnId(columns.get(option.getColumnId()).getId());
				}
			});
			return rows.size();
		}

		private static Criterion in(String property, Map<Long, ?> copies) {
			return copies.isEmpty() ? null : Restrictions.in(property, copies.keySet());
		}

		/** Os ids dos campos de documento podem coincidir com os dos campos de nível. */
		private static Criterion ofAttributes(Map<Long, Attribute> attributes) {
			return attributes.isEmpty() ? null : Restrictions.and(in("attributeId", attributes), Restrictions.eq("isDocument", false));
		}

		/** @return cada cópia, pelo id do original. Copia também os excluídos, que ainda têm quem aponte para eles. */
		private <E extends SimpleLogicalDeletableEntity> Map<Long, E> copyAll(Class<E> type, Criterion owner, Consumer<E> relink) {
			if (owner == null) {
				return Collections.emptyMap();
			}
			Map<Long, E> copies = new HashMap<>();
			Criteria criteria = this.session.createCriteria(type).add(owner).setResultTransformer(Criteria.DISTINCT_ROOT_ENTITY);
			for (Object source : criteria.list()) {
				E copy = this.copyOf(type.cast(source));
				relink.accept(copy);
				this.session.save(copy);
				copies.put(type.cast(source).getId(), copy);
			}
			return copies;
		}

		@SuppressWarnings("unchecked")
		private <E> E copyOf(E entity) {
			Object source = Hibernate.unproxy(entity);
			ClassMetadata type = this.session.getSessionFactory().getClassMetadata(source.getClass());
			Object[] values = type.getPropertyValues(source);
			for (int i = 0; i < values.length; i++) {
				if (type.getPropertyTypes()[i].isCollectionType()) {
					values[i] = null; // os filhos são copiados à parte
				}
			}
			E copy = (E) type.instantiate(null, (SharedSessionContractImplementor) this.session);
			type.setPropertyValues(copy, values);
			return copy;
		}
	}
}
