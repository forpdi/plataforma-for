package org.forpdi.planning.fields.budget;

import java.util.Date;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

import org.forpdi.core.company.Company;

import br.com.caelum.vraptor.boilerplate.SimpleLogicalDeletableEntity;


@Entity(name = BudgetElement.TABLE)
@Table(name = BudgetElement.TABLE)
public class BudgetElement extends SimpleLogicalDeletableEntity{	
	public static final String TABLE = "fpdi_budget_element";
	private static final long serialVersionUID = 1L;
	
	@Column(nullable=false)
	private String subAction;
	
	@Column(nullable=false)
	private Double budgetLoa;
	
	@Column(nullable=false)
	private Double balanceAvailable;
	
	@Column(nullable=false)
	private Long linkedObjects = 0l;
	
	private Date creation = new Date();
	
	@ManyToOne(targetEntity=Company.class, optional=false, fetch=FetchType.EAGER)
	private Company company;

	@Transient
	private Long exportCompanyId;

	public String getSubAction() {
		return subAction;
	}

	public void setSubAction(String subAction) {
		this.subAction = subAction;
	}

	public double getBudgetLoa() {
		return budgetLoa;
	}

	public void setBudgetLoa(double budgetLoa) {
		this.budgetLoa = budgetLoa;
	}

	public double getBalanceAvailable() {
		return balanceAvailable;
	}

	public void setBalanceAvailable(double balanceAvailable) {
		this.balanceAvailable = balanceAvailable;
	}

	public Long getLinkedObjects() {
		return linkedObjects;
	}

	public void setLinkedObjects(Long linkedObjects) {
		this.linkedObjects = linkedObjects;
	}
	
	public Date getCreation() {
		return creation;
	}

	public void setCreation(Date creation) {
		this.creation = creation;
	}

	public Company getCompany() {
		return company;
	}

	public void setCompany(Company company) {
		this.company = company;
	}
	
	public Long getExportCompanyId() {
		return exportCompanyId;
	}

	public void setExportCompanyId(Long exportCompanyId) {
		this.exportCompanyId = exportCompanyId;
	}

}