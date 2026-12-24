package org.forpdi.planning.fields.budget;

import org.forpdi.core.abstractions.BusinessRuleException;
import java.util.Collections;
import java.util.Date;
import java.util.List;

import jakarta.enterprise.context.RequestScoped;

import org.forpdi.core.company.Company;
import org.forpdi.planning.structure.StructureLevelInstance;
import org.hibernate.Criteria;
import org.hibernate.LockOptions;
import org.hibernate.Session;
import org.hibernate.criterion.Order;
import org.hibernate.criterion.Projections;
import org.hibernate.criterion.Restrictions;

import br.com.caelum.vraptor.boilerplate.HibernateBusiness;
import br.com.caelum.vraptor.boilerplate.bean.PaginatedList;
import br.com.caelum.vraptor.boilerplate.util.GeneralUtils;

@RequestScoped
public class BudgetBS extends HibernateBusiness {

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
			Double committed = (Double) session.createCriteria(Budget.class).add(Restrictions.eq("deleted", false))
					.add(Restrictions.eq("budgetElement", element)).setProjection(Projections.sum("committed"))
					.uniqueResult();
			double balance = budgetLoa - (committed == null ? 0 : committed);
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
			lock(session, element);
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
			double current = 0;
			if (budget.getId() != null) {
				release(session, budget);
				if (target.getId().equals(budget.getBudgetElement().getId()) && budget.getCommitted() != null) {
					current = budget.getCommitted();
				}
			}
			lock(session, target);
			requireActive(target);
			// Com o saldo negativo por uma importação ou cópia, ainda é possível manter ou reduzir o valor.
			if (committed > target.getBalanceAvailable() && committed > current) {
				throw new BusinessRuleException("Valor do empenhado não pode ser maior que o saldo disponível!");
			}
			target.setBalanceAvailable(target.getBalanceAvailable() - committed);
			target.setLinkedObjects(target.getLinkedObjects() + 1);
			budget.setBudgetElement(target);
			budget.setSubAction(target.getSubAction());
			budget.setCommitted(committed);
			budget.setRealized(realized);
			budget.setCreation(new Date());
			budget.setDeleted(false);
			session.saveOrUpdate(budget);
			session.flush();
		});
	}

	/** Exclui o orçamento e devolve o valor empenhado ao elemento orçamentário. */
	public void remove(Budget budget) {
		this.dao.execute(session -> {
			release(session, budget);
			budget.setDeleted(true);
			session.saveOrUpdate(budget);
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
		Object[] totals = (Object[]) session.createCriteria(Budget.class).add(Restrictions.eq("deleted", false))
				.add(Restrictions.eq("budgetElement", element)).setProjection(Projections.projectionList()
						.add(Projections.sum("committed")).add(Projections.rowCount())).uniqueResult();
		element.setBalanceAvailable(element.getBudgetLoa() - (totals[0] == null ? 0 : (Double) totals[0]));
		element.setLinkedObjects((Long) totals[1]);
		session.persist(element);
	}

	private static void release(Session session, Budget budget) {
		// Relê também o orçamento: outra requisição pode ter devolvido ou alterado o valor dele.
		String name = budget.getName();
		session.refresh(budget, LockOptions.UPGRADE);
		if (budget.isDeleted()) {
			throw new BusinessRuleException("Orçamento inválido.");
		}
		budget.setName(name);
		BudgetElement element = budget.getBudgetElement();
		lock(session, element);
		double committed = budget.getCommitted() == null ? 0 : budget.getCommitted();
		element.setBalanceAvailable(element.getBalanceAvailable() + committed);
		element.setLinkedObjects(Math.max(0, element.getLinkedObjects() - 1));
		session.flush();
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

	/** Converte um valor digitado com vírgula ou ponto decimal. Vazio equivale a zero. */
	public static double parseAmount(String text) {
		if (GeneralUtils.isEmpty(text)) {
			return 0;
		}
		try {
			return requireAmount(Double.valueOf(text.trim().replace(',', '.')));
		} catch (NumberFormatException ex) {
			throw new BusinessRuleException("Informe um valor válido, maior ou igual a zero.");
		}
	}
}
