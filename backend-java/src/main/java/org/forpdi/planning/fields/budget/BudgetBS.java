package org.forpdi.planning.fields.budget;

import org.forpdi.core.abstractions.BusinessRuleException;
import java.util.Collections;
import java.util.Date;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import java.util.Objects;
import java.util.regex.Pattern;

import jakarta.enterprise.context.RequestScoped;

import org.forpdi.core.company.Company;
import org.forpdi.planning.plan.PlanMacro;
import org.forpdi.planning.structure.StructureLevelInstance;
import org.hibernate.Criteria;
import org.hibernate.LockOptions;
import org.hibernate.Session;
import org.hibernate.criterion.Order;
import org.hibernate.criterion.Projection;
import org.hibernate.criterion.Projections;
import org.hibernate.criterion.Restrictions;

import br.com.caelum.vraptor.boilerplate.HibernateBusiness;
import br.com.caelum.vraptor.boilerplate.HibernateDAO;
import br.com.caelum.vraptor.boilerplate.bean.PaginatedList;
import br.com.caelum.vraptor.boilerplate.util.GeneralUtils;

@RequestScoped
public class BudgetBS extends HibernateBusiness {

	private static final Projection TOTALS = Projections.projectionList().add(Projections.sum("committed"))
			.add(Projections.rowCount());

	/**
	 * Salva um elemento orçamentário.
	 * 
	 * @param budget
	 *            Elemento orçamentario a ser salvo.
	 * @return void.
	 */
	public void saveBudgetElement(BudgetElement budgetElement) {
		budgetElement.setDeleted(false);
		this.persist(budgetElement);
	}

	/**
	 * Retornar lista de elementos orçamentários.
	 * 
	 * @return BudgetSimulationDB Lista de ação orçamentária.
	 */
	public PaginatedList<BudgetElement> listBudgetElement(Company company) {
		PaginatedList<BudgetElement> list = new PaginatedList<BudgetElement>();
		Criteria criteria = this.dao.newCriteria(BudgetElement.class).add(Restrictions.eq("deleted", false))
				.add(Restrictions.eq("company", company));

		list.setList(this.dao.findByCriteria(criteria, BudgetElement.class));

		return list;
	}

	public List<BudgetElement> listAllBudgetElementsByCompany(Company company) {
		Criteria criteria = this.dao.newCriteria(BudgetElement.class)
			.add(Restrictions.eq("company", company));
		return this.dao.findByCriteria(criteria, BudgetElement.class);
	}

	public List<Budget> listAllBudgetsByElementsAndLevelInstances(
			List<BudgetElement> budgetElements, List<StructureLevelInstance> structureLevelInstances) {
		if (GeneralUtils.isEmpty(budgetElements) || GeneralUtils.isEmpty(structureLevelInstances)) {
			return Collections.emptyList();
		}
		Criteria criteria = this.dao.newCriteria(Budget.class).add(Restrictions.in("budgetElement", budgetElements))
				.add(Restrictions.in("levelInstance", structureLevelInstances));
		return this.dao.findByCriteria(criteria, Budget.class);
	}


	/**
	 * Buscar Elemento Orçamentário.
	 * 
	 * @param id
	 *            Id do elemento orçamentário.
	 * @return Elemento orçamentário.
	 */
	public BudgetElement budgetElementExistsById(Long id) {
		Criteria criteria = this.dao.newCriteria(BudgetElement.class).add(Restrictions.eq("deleted", false))
				.add(Restrictions.eq("id", id));

		return (BudgetElement) criteria.uniqueResult();
	}

	public BudgetElement budgetElementExistsBySubActionAndCompany(String subAction, Company company) {
		Criteria criteria = this.dao.newCriteria(BudgetElement.class).add(Restrictions.eq("deleted", false))
				.add(Restrictions.eq("subAction", subAction).ignoreCase()).add(Restrictions.eq("company", company))
				.addOrder(Order.asc("id")).setMaxResults(1);

		return (BudgetElement) criteria.uniqueResult();
	}

	/**
	 * Altera o nome e o valor de um elemento orçamentário e refaz o saldo a partir dos
	 * orçamentos vinculados, com o elemento bloqueado.
	 */
	public void update(BudgetElement element, String subAction, double budgetLoa) {
		requireAmount(budgetLoa);
		this.dao.execute(session -> {
			lock(session, element);
			requireActive(element);
			double balance = budgetLoa - committedOf((Object[]) activeBudgets(session).add(Restrictions.eq("budgetElement", element))
					.setProjection(TOTALS).uniqueResult());
			if (balance < 0 && budgetLoa < element.getBudgetLoa()) {
				throw new BusinessRuleException("Orçamento loa não permitido.");
			}
			element.setSubAction(subAction);
			element.setBudgetLoa(budgetLoa);
			element.setBalanceAvailable(balance);
			session.persist(element);
		});
	}

	/** Exclui um elemento orçamentário que não tenha orçamentos vinculados. */
	public void deleteElement(BudgetElement element) {
		this.dao.execute(session -> {
			settle(session, element); // as versões anteriores não contavam os orçamentos das cópias de planos
			requireActive(element);
			if (element.getLinkedObjects() > 0) {
				throw new BusinessRuleException(
						"Não foi possivél deletar, elemento orçamentario possui orçamento relacionado.");
			}
			element.setDeleted(true);
			session.persist(element);
		});
	}

	/**
	 * Buscar lista de Bugtes.
	 * 
	 * @param StructureLevelInstance
	 *            structure instance level
	 * @return List<Budget> Lista de orçamentos.
	 */
	public List<Budget> listBudgetByLevelInstance(StructureLevelInstance level){		
		Criteria criteria = this.dao.newCriteria(Budget.class).add(Restrictions.eq("deleted", false))
				.add(Restrictions.eq("levelInstance", level));
		List<Budget> list = this.dao.findByCriteria(criteria, Budget.class);
		return list;
	}
	
	/**
	 * Buscar lista de Bugtes. Inclusive deletados.
	 * 
	 * @param StructureLevelInstance
	 *            structure instance level
	 * @return List<Budget> Lista de orçamentos.
	 */
	public List<Budget> listAllBudgetByLevelInstance(StructureLevelInstance level){		
		Criteria criteria = this.dao.newCriteria(Budget.class).add(Restrictions.eq("levelInstance", level));
		List<Budget> list = this.dao.findByCriteria(criteria, Budget.class);
		return list;
	}


	/**
	 * Grava um orçamento e atualiza os saldos dos elementos orçamentários na mesma
	 * transação. O valor devolvido ao saldo é sempre o que está gravado.
	 *
	 * @param budget
	 *            Orçamento novo, ou já gravado, com nome e nível definidos.
	 * @param target
	 *            Elemento orçamentário que passa a pagar o orçamento.
	 * @throws IllegalArgumentException
	 *             se os valores não forem válidos ou não houver saldo
	 */
	public void allocate(Budget budget, BudgetElement target, double committed, double realized) {
		requireAmount(committed);
		requireAmount(realized);
		if (realized > committed) {
			throw new BusinessRuleException("Valor do realizado não pode ser maior que o valor do empenhado!");
		}
		this.dao.execute(session -> {
			BudgetElement previous = null;
			double current = 0;
			if (budget.getId() != null) {
				reload(session, budget);
				previous = budget.getBudgetElement();
				if (previous.getId().equals(target.getId()) && budget.getCommitted() != null) {
					current = budget.getCommitted();
				}
			}
			// Na mesma ordem em todas as operações, para que uma não espere pela outra em círculo.
			Stream.of(target, previous).filter(Objects::nonNull).sorted(Comparator.comparing(BudgetElement::getId))
					.forEach(element -> lock(session, element));
			requireActive(target);
			settle(session, target);
			// Com o saldo negativo por uma importação ou cópia, ainda é possível manter ou reduzir o valor.
			if (committed > target.getBalanceAvailable() + current && committed > current) {
				throw new BusinessRuleException("Valor do empenhado não pode ser maior que o saldo disponível!");
			}
			budget.setBudgetElement(target);
			budget.setSubAction(target.getSubAction());
			budget.setCommitted(committed);
			budget.setRealized(realized);
			budget.setCreation(new Date());
			budget.setDeleted(false);
			session.saveOrUpdate(budget);
			settle(session, target);
			if (previous != null) {
				settle(session, previous);
			}
		});
	}

	/** Exclui o orçamento e devolve o valor empenhado ao elemento orçamentário. */
	public void remove(Budget budget) {
		this.dao.execute(session -> {
			reload(session, budget);
			budget.setDeleted(true);
			session.saveOrUpdate(budget);
			settle(session, budget.getBudgetElement());
		});
	}

	/**
	 * Refaz o saldo e a quantidade de vínculos a partir dos orçamentos gravados, com o elemento
	 * bloqueado. Um elemento excluído, que ainda pode ter orçamentos de versões anteriores, não muda.
	 */
	public static void settle(Session session, BudgetElement element) {
		session.flush();
		lock(session, element);
		if (element.isDeleted()) {
			return;
		}
		Object[] totals = (Object[]) activeBudgets(session).add(Restrictions.eq("budgetElement", element))
				.setProjection(TOTALS).uniqueResult();
		element.setBalanceAvailable(element.getBudgetLoa() - committedOf(totals));
		element.setLinkedObjects((Long) totals[1]);
		session.persist(element);
	}

	/** Refaz os saldos usados por um PDI que acabou de ser copiado ou excluído. */
	public void settlePlan(PlanMacro macro) {
		this.dao.execute(session -> {
			Criteria criteria = session.createCriteria(Budget.class).add(Restrictions.eq("deleted", false))
					.createAlias("levelInstance", "level").createAlias("level.plan", "plan")
					.add(Restrictions.eq("plan.parent", macro)).setProjection(Projections.distinct(Projections.property("budgetElement.id")));
			this.dao.findByCriteria(criteria, Long.class).stream().sorted()
					.forEach(id -> settle(session, session.get(BudgetElement.class, id)));
		});
	}

	/** As versões anteriores não contavam os orçamentos das cópias nem devolviam os dos PDIs excluídos. */
	public static void settleAll(HibernateDAO dao) {
		List<Long> ids = dao.findByCriteria(dao.newCriteria(BudgetElement.class).add(Restrictions.eq("deleted", false))
				.addOrder(Order.asc("id")).setProjection(Projections.id()), Long.class);
		dao.execute(session -> ids.forEach(id -> settle(session, session.get(BudgetElement.class, id))));
	}

	/** Excluir um PDI ou um plano não exclui os níveis dele, e os orçamentos deixariam de aparecer sem devolver o saldo. */
	private static Criteria activeBudgets(Session session) {
		return session.createCriteria(Budget.class).add(Restrictions.eq("deleted", false))
				.createAlias("levelInstance", "level").add(Restrictions.eq("level.deleted", false))
				.createAlias("level.plan", "plan").add(Restrictions.eq("plan.deleted", false))
				.createAlias("plan.parent", "macro").add(Restrictions.eq("macro.deleted", false));
	}

	private static double committedOf(Object[] totals) {
		return totals[0] == null ? 0 : (Double) totals[0];
	}

	/** Relê o orçamento com bloqueio: outra requisição pode tê-lo alterado ou excluído. */
	private static void reload(Session session, Budget budget) {
		String name = budget.getName();
		session.refresh(budget, LockOptions.UPGRADE);
		if (budget.isDeleted()) {
			throw new BusinessRuleException("Orçamento inválido.");
		}
		budget.setName(name);
	}

	/** Relê o saldo com bloqueio, para que duas alterações simultâneas não gastem o mesmo valor. */
	private static void lock(Session session, BudgetElement element) {
		session.refresh(element, LockOptions.UPGRADE);
	}

	private static void requireActive(BudgetElement element) {
		if (element.isDeleted()) {
			throw new BusinessRuleException("Sub ação inválida!");
		}
	}

	/** @throws IllegalArgumentException se o valor for negativo ou não for um número */
	public static double requireAmount(Double value) {
		if (value == null || value.isNaN() || value.isInfinite() || value < 0) {
			throw new BusinessRuleException("Informe um valor válido, maior ou igual a zero.");
		}
		return value;
	}

	/** Milhares separados por ponto, com ou sem centavos: 1.000 ou 9.876,54. */
	private static final Pattern THOUSANDS = Pattern.compile("[1-9]\\d{0,2}(\\.\\d{3})+(,\\d*)?");

	/** Converte um valor digitado com vírgula ou ponto decimal. Vazio equivale a zero. */
	public static double parseAmount(String text) {
		if (GeneralUtils.isEmpty(text)) {
			return 0;
		}
		try {
			String digits = THOUSANDS.matcher(text.trim()).matches() ? text.trim().replace(".", "") : text.trim();
			return requireAmount(Double.valueOf(digits.replace(',', '.')));
		} catch (NumberFormatException ex) {
			throw new BusinessRuleException("Informe um valor válido, maior ou igual a zero.");
		}
	}
}
