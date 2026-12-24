package org.forrisco.core.item;

import java.util.ArrayList;
import java.util.List;

import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import org.forpdi.system.ArchiveBS;
import org.forpdi.core.abstractions.AbstractController;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.core.user.authz.Permissioned;
import org.forrisco.core.plan.PlanRisk;
import org.forrisco.core.plan.permissions.ManagePlanRiskPermission;

import br.com.caelum.vraptor.Consumes;
import br.com.caelum.vraptor.Controller;
import br.com.caelum.vraptor.Delete;
import br.com.caelum.vraptor.Get;
import br.com.caelum.vraptor.Post;
import br.com.caelum.vraptor.boilerplate.NoCache;
import br.com.caelum.vraptor.boilerplate.bean.PaginatedList;
import br.com.caelum.vraptor.boilerplate.util.GeneralUtils;

/**
 * @author Juliano Afonso
 */

@Controller
public class PlanRiskItemController extends AbstractController {

	@Inject private ArchiveBS archives;

	@Inject private PlanRiskItemBS planRiskItemBS;
	
	protected static final String PATH = BASEPATH +"/planrisk/item";
	
	/**
	 * Retorna itens.
	 * 
	 * @param PlanRisk Id do plano de risco a ser retornado.
	 * @return <List> item
	 */
	@Get(PATH + "")
	@NoCache
	@Permissioned
	public void listItens(@NotNull Long planRiskId) {
		try {
			PlanRisk planRisk = this.planRiskItemBS.exists(planRiskId, PlanRisk.class);
			
			if(planRisk == null) {
				this.fail("Plano de Risco não encontrado");
				return;
			}
			
			PaginatedList<PlanRiskItem> itens = this.planRiskItemBS.listItensByPlanRisk(planRisk);
			this.success(itens);
		} catch (Throwable ex) {
			LOGGER.error("Unexpected runtime error", ex);
			this.fail(ex);
		}
	}
	
	/**
	 * Salva um item
	 *  
	 * @return void
	 */
	@Post(PATH + "/new")
	@Consumes
	@NoCache
	@Permissioned(value = AccessLevels.COMPANY_ADMIN, permissions = { ManagePlanRiskPermission.class })
	public void saveItem(@NotNull @Valid PlanRiskItem planRiskItem) {
		try {
			
			PlanRisk plan = planRiskItem.getPlanRisk() == null ? null
					: this.planRiskItemBS.exists(planRiskItem.getPlanRisk().getId(), PlanRisk.class);
			if (GeneralUtils.isInvalid(plan)) {
				this.fail("Plano de Risco não encontrado");
				return;
			}
			
			this.transactions.runExclusively(plan, () -> {
				planRiskItem.setId(null);
				planRiskItem.setPlanRisk(plan);
				this.planRiskItemBS.save(planRiskItem);
				for (PlanRiskItemField field : planRiskItem.getPlanRiskItemField()) {
					field.setId(null);
					field.setPlanRiskItem(planRiskItem);
					this.planRiskItemBS.save(field);
				}
			});
			this.success(planRiskItem);
			
		} catch (Throwable ex) {
			LOGGER.error("Unexpected runtime error", ex);
			this.fail(ex);
		}
	}
	
	/**
	 * Salva um subitem
	 *  
	 * @return void
	 */
	@Post(PATH + "/new/subitem")
	@Consumes
	@NoCache
	@Permissioned(value = AccessLevels.COMPANY_ADMIN, permissions = { ManagePlanRiskPermission.class })
	public void saveSubItem(@NotNull @Valid PlanRiskSubItem planRiskSubItem) {
		try {
			
			PlanRiskItem item = planRiskSubItem.getPlanRiskItem() == null ? null
					: this.planRiskItemBS.exists(planRiskSubItem.getPlanRiskItem().getId(), PlanRiskItem.class);
			if (GeneralUtils.isInvalid(item)) {
				this.fail("Item vinculado não encontrado");
				return;
			}
			
			this.transactions.runExclusively(item.getPlanRisk(), item, () -> {
				planRiskSubItem.setId(null);
				planRiskSubItem.setPlanRiskItem(item);
				this.planRiskItemBS.save(planRiskSubItem);
				for (PlanRiskSubItemField field : planRiskSubItem.getPlanRiskSubItemField()) {
					field.setId(null);
					field.setPlanRiskSubItem(planRiskSubItem);
					this.planRiskItemBS.save(field);
				}
			});
			this.success(planRiskSubItem);
			
		} catch (Throwable ex) {
			LOGGER.error("Unexpected runtime error", ex);
			this.fail(ex);
		}
	}
	
	/**
	 * Duplica uma lista de itens
	 *  
	 *  @Param List<PlanRiskItem>lista de ites
	 *  @Param PlanRisk plano a ser vinculado o item duplicado
	 *  
	 * @return void
	 */
	@Post(PATH + "/duplicate")
	@Consumes
	@NoCache
	@Permissioned(value = AccessLevels.COMPANY_ADMIN, permissions = { ManagePlanRiskPermission.class })
	public void duplicateItem(@NotNull @Valid List<PlanRiskItem> itens, PlanRisk planRisk) {
		try {
			
			PlanRisk plan = this.planRiskItemBS.exists(planRisk.getId(), PlanRisk.class);
			
			if(plan == null || plan.isDeleted()) {
				this.fail("Plano de Risco não encontrado");
				return;
			}
			
			
			List<PlanRiskItem> result = new ArrayList<>();
			
			this.transactions.runExclusively(plan, () -> {
				for(PlanRiskItem planRiskItem : itens) {

					PlanRiskItem item = this.planRiskItemBS.exists(planRiskItem.getId(), PlanRiskItem.class);

					if(item == null || item.isDeleted()) {
						//this.fail("Item não encontrado");
						//return;
						continue;
					}

					planRiskItem.setId(null);
					planRiskItem.setDescription(item.getDescription());
					planRiskItem.setName(item.getName());
					planRiskItem.setPlanRisk(plan);

					this.planRiskItemBS.save(planRiskItem);

					result.add(planRiskItem);

					PaginatedList<PlanRiskItemField> fields = this.planRiskItemBS.listFieldsByPlanRiskItem(item);
					PaginatedList<PlanRiskSubItem> subitens = this.planRiskItemBS.listSubItemByItem(item);


					//fields
					for(PlanRiskItemField field :fields.getList()) {

						PlanRiskItemField f= new PlanRiskItemField();
						f.setPlanRiskItem(planRiskItem);
						f.setDescription(field.getDescription());
						f.setFileLink(field.getFileLink());
						f.setName(field.getName());
						f.setText(field.isText());
						f.setValue(field.getValue());
						f.setId(null);
						this.planRiskItemBS.save(f);
					}

					//subitens
					for(PlanRiskSubItem subitem :subitens.getList()) {

						PlanRiskSubItem sub = new PlanRiskSubItem();

						sub.setId(null);
						sub.setPlanRiskItem(planRiskItem);
						sub.setDescription(subitem.getDescription());
						sub.setName(subitem.getName());	
						this.planRiskItemBS.save(sub);

						//subfields
						 PaginatedList<PlanRiskSubItemField> subfields = this.planRiskItemBS.listSubFieldsBySubItem(subitem);

						for( PlanRiskSubItemField subfield : subfields.getList()) {

							PlanRiskSubItemField sf= new PlanRiskSubItemField();
							sf.setPlanRiskSubItem(sub);
							sf.setDescription(subfield.getDescription());
							sf.setFileLink(subfield.getFileLink());
							sf.setName(subfield.getName());
							sf.setText(subfield.isText());
							sf.setValue(subfield.getValue());
							sf.setId(null);
							this.planRiskItemBS.save(sf);
						}

					}

				}
			});

			PaginatedList<PlanRiskItem> list = new PaginatedList<PlanRiskItem>();
			list.setList(result);
			list.setTotal((long) result.size());
			this.success(list);
		} catch (Throwable ex) {
			LOGGER.error("Unexpected runtime error", ex);
			this.fail(ex);
		}
	}
	
	
	/**
	 * Retorna as informações e os Campos de um Subitem
	 * @param id do item a ser consultado
	 *  
	 * @return void
	 */
	@Get(PATH + "/sub-itens/{id}")
	@NoCache
	@Permissioned
	public void listSubitens(Long id) {
		try {
			PlanRiskItem planRiskItem = this.planRiskItemBS.exists(id, PlanRiskItem.class);
			
			if (planRiskItem == null) {
				this.fail("O Item solicitado não foi encontrado.");
			} else {
				PaginatedList<PlanRiskSubItem> itens = this.planRiskItemBS.listSubItemByItem(planRiskItem);
				this.success(itens);
			}
			
		} catch (Throwable ex) {
			LOGGER.error("Unexpected runtime error", ex);
			this.fail(ex);
		}
	}
	
	
	/**
	 * Retorna as informações e os Campos de todos os Subitens
	 * @param id do item a ser consultado
	 *  
	 * @return void
	 */
	@Get(PATH + "/allsubitens/{id}")
	@NoCache
	@Permissioned
	public void listAllSubitens(Long id) {
		try {
			PlanRisk planRisk = this.planRiskItemBS.exists(id, PlanRisk.class);
			
			if (planRisk == null) {
				this.fail("O Plano solicitado não foi encontrado.");
			} else {
				
				PaginatedList<PlanRiskItem> itens = this.planRiskItemBS.listItensByPlanRisk(planRisk);
				PaginatedList<PlanRiskSubItem> subitens = new PaginatedList<>();
				List<PlanRiskSubItem> list= new ArrayList<>();
				
				for(PlanRiskItem item : itens.getList()) {
					PaginatedList<PlanRiskSubItem> subitem = this.planRiskItemBS.listSubItemByItem(item);
					list.addAll(subitem.getList());
				}
			
				subitens.setList(list);
				subitens.setTotal((long) list.size());
				this.success(subitens);
			}
			
		} catch (Throwable ex) {
			LOGGER.error("Unexpected runtime error", ex);
			this.fail(ex);
		}
	}

	
	/**
	 * Retorna as informaçõesde um Item
	 * @param id do item a ser detalhado
	 *  
	 * @return void
	 */
	@Get(PATH + "/{id}")
	@NoCache
	@Permissioned
	public void detailItem(Long id) {
		try {
			PlanRiskItem planRiskItem = this.planRiskItemBS.exists(id, PlanRiskItem.class);
			
			if (planRiskItem == null) {
				this.fail("O Item solicitado não foi encontrado.");
			} else {
				planRiskItem.setPlanRiskItemField(this.planRiskItemBS.listFieldsByPlanRiskItem(planRiskItem).getList());
				this.success(planRiskItem);
			}
		} catch (Throwable e) {
			LOGGER.error("Unexpected runtime error", e);
			this.fail(e);
		}
	}
	
	/**
	 * Retorna as informaçõesde um subitem
	 * @param id do subitem a ser detalhado
	 *  
	 * @return void
	 */
	@Get(PATH + "/subitem/{id}")
	@NoCache
	@Permissioned
	public void detailSubItem(@NotNull Long id) {
		try {
			PlanRiskSubItem planRiskSubItem = this.planRiskItemBS.exists(id, PlanRiskSubItem.class);
			
			if (planRiskSubItem == null) {
				this.fail("O Subitem solicitado não foi encontrado.");
			} else {
				planRiskSubItem.setPlanRiskSubItemField(this.planRiskItemBS.listSubFieldsBySubItem(planRiskSubItem).getList());
				this.success(planRiskSubItem);
			}
		} catch (Throwable e) {
			LOGGER.error("Unexpected runtime error", e);
			this.fail(e);
		}
	}
	
	/**
	 * Atualiza campos e título do item
	 * @param planRiskItem
	 */
	@Post( PATH + "/update")
	@Consumes
	@NoCache
	@Permissioned(value = AccessLevels.COMPANY_ADMIN, permissions = { ManagePlanRiskPermission.class })
	public void updatePlanRiskItem(@NotNull @Valid PlanRiskItem planRiskItem) {
		try {
			PlanRiskItem existent = planRiskItemBS.exists(planRiskItem.getId(), PlanRiskItem.class);
			
			if (GeneralUtils.isInvalid(existent)) {
				this.result.notFound();
				return;
			}
			
			if(existent.getPlanRisk() == null) {
				this.fail("Item sem plano de risco associado");	
				return;
			}
			
			this.transactions.runExclusively(existent.getPlanRisk(), existent, () -> {
				for (PlanRiskItemField field : this.planRiskItemBS.listFieldsByPlanRiskItem(existent).getList()) {
					this.planRiskItemBS.delete(field);
				}
				for (PlanRiskItemField field : planRiskItem.getPlanRiskItemField()) {
					field.setId(null);
					field.setPlanRiskItem(existent);
					this.planRiskItemBS.save(field);
				}
				existent.setDescription(planRiskItem.getDescription());
				existent.setName(planRiskItem.getName());
				this.planRiskItemBS.persist(existent);
			});
			this.archives.deleteReleased();
			this.success(existent);
			
		} catch (Throwable e) {
			LOGGER.error("Unexpected runtime error", e);
			this.fail(e);
		}
	}
	
	/**
	 * Atualiza subitem eseus campos
	 * @param planRiskSubItem
	 */
	@Post( PATH + "/update-subitem")
	@Consumes
	@NoCache
	@Permissioned(value = AccessLevels.COMPANY_ADMIN, permissions = { ManagePlanRiskPermission.class })
	public void updatePlanRiskSubItem(@NotNull @Valid PlanRiskSubItem planRiskSubItem) {
		try {
			PlanRiskSubItem existent = planRiskItemBS.exists(planRiskSubItem.getId(), PlanRiskSubItem.class);
			
			if (GeneralUtils.isInvalid(existent)) {
				this.result.notFound();
				return;
			}
			
			if(existent.getPlanRiskItem() == null) {
				this.fail("Subitem sem item associado");	
				return;
			}
			
			this.transactions.runExclusively(existent.getPlanRiskItem().getPlanRisk(), existent, () -> {
				for (PlanRiskSubItemField field : this.planRiskItemBS.listSubFieldsBySubItem(existent).getList()) {
					this.planRiskItemBS.delete(field);
				}
				for (PlanRiskSubItemField field : planRiskSubItem.getPlanRiskSubItemField()) {
					field.setId(null);
					field.setPlanRiskSubItem(existent);
					this.planRiskItemBS.save(field);
				}
				existent.setDescription(planRiskSubItem.getDescription());
				existent.setName(planRiskSubItem.getName());
				this.planRiskItemBS.persist(existent);
			});
			this.archives.deleteReleased();
			this.success(existent);
			
		} catch (Throwable e) {
			LOGGER.error("Unexpected runtime error", e);
			this.fail(e);
		}
	}
	
	/**
	 * Deleta um item do plano de risco
	 * @param id
	 */
	@Delete(PATH + "/{id}")
	@NoCache
	@Permissioned(value = AccessLevels.COMPANY_ADMIN, permissions = { ManagePlanRiskPermission.class })
	public void deletePlanRiskItem(@NotNull Long id) {
		try {
			PlanRiskItem planRiskItem = this.planRiskItemBS.exists(id, PlanRiskItem.class);
			
			if (GeneralUtils.isInvalid(planRiskItem)) {
				this.result.notFound();
				return;
			}
			
			this.transactions.runExclusively(planRiskItem.getPlanRisk(), planRiskItem, () -> {
				for (PlanRiskItemField field : this.planRiskItemBS.listFieldsByPlanRiskItem(planRiskItem).getList()) {
					this.planRiskItemBS.delete(field);
				}
				this.planRiskItemBS.deleteSubItens(planRiskItem);
				this.planRiskItemBS.delete(planRiskItem);
			});
			this.archives.deleteReleased();
			this.success(planRiskItem);
			
		} catch (Throwable ex) {
			LOGGER.error("Unexpected runtime error", ex);
			this.fail(ex);
		}
	}
	
	/**
	 * Deleta um subitem do plano de risco
	 * @param id
	 */
	@Delete(PATH + "/delete-subitem/{id}")
	@NoCache
	@Permissioned(value = AccessLevels.COMPANY_ADMIN, permissions = { ManagePlanRiskPermission.class })
	public void deletePlanRiskSubItem(@NotNull Long id) {
		try {
			PlanRiskSubItem planRiskSubItem = this.planRiskItemBS.exists(id, PlanRiskSubItem.class);
			
			if (GeneralUtils.isInvalid(planRiskSubItem)) {
				this.result.notFound();
				return;
			}
			
			this.transactions.runExclusively(planRiskSubItem.getPlanRiskItem().getPlanRisk(), planRiskSubItem, () -> {
				for (PlanRiskSubItemField field : this.planRiskItemBS.listSubFieldsBySubItem(planRiskSubItem).getList()) {
					this.planRiskItemBS.delete(field);
				}
				this.planRiskItemBS.delete(planRiskSubItem);
			});
			this.archives.deleteReleased();
			this.success(planRiskSubItem);
		} catch (Throwable ex) {
			LOGGER.error("Unexpected runtime error", ex);
			this.fail(ex);
		}
	}

}
