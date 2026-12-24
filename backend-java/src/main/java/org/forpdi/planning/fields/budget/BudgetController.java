package org.forpdi.planning.fields.budget;

import org.forpdi.core.abstractions.BusinessRuleException;
import jakarta.inject.Inject;
import jakarta.validation.constraints.NotNull;

import org.forpdi.core.abstractions.AbstractController;
import org.forpdi.core.company.Company;
import org.forpdi.core.company.CompanyBS;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.core.user.authz.Permissioned;
import org.forpdi.planning.permissions.ManagePlanPermission;
import jakarta.validation.constraints.NotEmpty;

import br.com.caelum.vraptor.Consumes;
import br.com.caelum.vraptor.Controller;
import br.com.caelum.vraptor.Get;
import br.com.caelum.vraptor.Post;
import br.com.caelum.vraptor.boilerplate.NoCache;
import br.com.caelum.vraptor.boilerplate.bean.PaginatedList;

@Controller
public class BudgetController extends AbstractController {

	@Inject
	private BudgetBS bs;
	@Inject
	private CompanyBS companyBs;

	/**
	 * Salvar um novo elemento orçamentário, relacionando a uma instancia company
	 *
	 * @param subAction,
	 *            sub ação orçamentaria
	 * @param instanceId,
	 *            id da instancia de nível
	 * 
	 * @return item, dto do orçamento salvo, com os valores conforme a sub ação
	 */
	@Post(BASEPATH + "/budget/element/create")
	@Consumes
	@NoCache
	@Permissioned(value = AccessLevels.MANAGER, permissions = { ManagePlanPermission.class })
	public void save(@NotEmpty String subAction, @NotEmpty String budgetLoa, @NotNull Long companyId) {

		try {
			Company company = this.companyBs.exists(companyId, Company.class);
			if (company == null) {
				this.fail("Empresa inválida!");
				return;
			}
			BudgetElement budget = this.bs.budgetElementExistsBySubActionAndCompany(subAction, company);
			if (budget != null) {
				this.fail("Nome de ação orcamentária já existente!");
				return;
			}

			double budgetLoaD = BudgetBS.parseAmount(budgetLoa);

			BudgetElement budgetElement = new BudgetElement();
			budgetElement.setCompany(company);
			budgetElement.setSubAction(subAction);
			budgetElement.setBudgetLoa(budgetLoaD);
			budgetElement.setBalanceAvailable(budgetLoaD);

			this.bs.saveBudgetElement(budgetElement);
			this.success(budgetElement);
		} catch (BusinessRuleException e) {
			this.fail(e);
		} catch (Throwable e) {
			LOGGER.error("Unexpected runtime error", e);
			this.fail(e);
		}
	}

	/**
	 * Listar todos elementos orçamentários de uma company
	 * 
	 * @param companyId
	 *            Id da company
	 * 
	 * @return list, todos as simulações de orçamento
	 */
	@Get(BASEPATH + "/budget/element/list/{companyId}")
	@NoCache
	@Permissioned
	public void listBudgetAction(Long companyId) {

		try {

			Company company = this.bs.exists(companyId, Company.class);

			if (company == null) {
				this.fail("A empresa solicitada não foi encontrada.");
				return;
			}

			PaginatedList<BudgetElement> list = this.bs.listBudgetElement(company);

			this.success(list);
		} catch (Throwable ex) {
			LOGGER.error("Unexpected runtime error", ex);
			this.fail(ex);
		}
	}

	/**
	 * Atualizar um Elemento orçamentário existente no banco de dados.
	 * 
	 * @param name,
	 *            novo nome do orçamento
	 * @param subAction,
	 *            nova sub ação orçametaria
	 * @param id,
	 *            referente ao orçamento existente
	 * 
	 * @return item, dto do orçamento atualizado
	 */
	@Post(BASEPATH + "/budget/element/update")
	@Consumes
	@NoCache
	@Permissioned(value = AccessLevels.MANAGER, permissions = { ManagePlanPermission.class })
	public void update(@NotNull Long idBudgetElement, @NotEmpty String subAction, @NotNull Double budgetLoa) {
		try {
			BudgetElement budgetElement = this.bs.budgetElementExistsById(idBudgetElement);

			if (budgetElement == null) {
				this.fail("Orçamento inválido.");
				return;
			}

			BudgetElement budgetElementNewName = this.bs.budgetElementExistsBySubActionAndCompany(subAction,
					budgetElement.getCompany());
			if (budgetElementNewName != null && !budgetElementNewName.getId().equals(budgetElement.getId())) {
				this.fail("Nome de ação orcamentária já existente!");
				return;
			}

			this.bs.update(budgetElement, subAction, budgetLoa);
			this.success(budgetElement);

		} catch (BusinessRuleException e) {
			this.fail(e);
		} catch (Throwable e) {
			LOGGER.error("Unexpected runtime error", e);
			this.fail(e);
		}

	}

	/**
	 * Excluir um elemento existente no banco de dados
	 * 
	 * @param id,
	 *            referente ao orçamento a ser excluido
	 * @return budget, orçamento excluído
	 */
	@Post(BASEPATH + "/budget/element/delete")
	@Consumes
	@NoCache
	@Permissioned(value = AccessLevels.MANAGER, permissions = { ManagePlanPermission.class })
	public void deleteBdget(@NotNull Long id) {
		try {
			BudgetElement budgetElement = this.bs.budgetElementExistsById(id);
			if (budgetElement == null) {
				this.fail("Orçamento inválido.");
				return;
			}

			this.bs.deleteElement(budgetElement);
			this.success(budgetElement);
		} catch (BusinessRuleException e) {
			this.fail(e);
		} catch (Throwable e) {
			LOGGER.error("Erro ao deletar o orçamento", e);
			this.fail(e);
		}
	}

}
