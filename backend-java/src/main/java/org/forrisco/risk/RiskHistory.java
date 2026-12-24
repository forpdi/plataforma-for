package org.forrisco.risk;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.forrisco.core.unit.Unit;

import br.com.caelum.vraptor.boilerplate.SimpleLogicalDeletableEntity;

/**
 * @author Matheus Nascimento
 * 
 */
@Entity(name = RiskHistory.TABLE)
@Table(name = RiskHistory.TABLE)
public class RiskHistory extends SimpleLogicalDeletableEntity {
	public static final String TABLE = "frisco_risk_history";
	private static final long serialVersionUID = 1L;

	
	@ManyToOne(targetEntity=RiskLevel.class, optional=false, fetch=FetchType.EAGER)
	private RiskLevel riskLevel;

	@ManyToOne(targetEntity=Unit.class, optional=false, fetch=FetchType.EAGER)
	private Unit unit;
	
	@Column(nullable=false)
	private int month;

	@Column(nullable=false)
	private int year;
	
	@Column(nullable=false)
	private boolean threat;

	@Column(nullable=false)
	private int quantity;

	public int getMonth() {
		return month;
	}

	public void setMonth(int month) {
		this.month = month;
	}

	public int getYear() {
		return year;
	}

	public void setYear(int year) {
		this.year = year;
	}

	public int getQuantity() {
		return quantity;
	}

	public void setQuantity(int quantity) {
		this.quantity = quantity;
	}

	public RiskLevel getRiskLevel() {
		return riskLevel;
	}

	public void setRiskLevel(RiskLevel riskLevel) {
		this.riskLevel = riskLevel;
	}

	public Unit getUnit() {
		return unit;
	}

	public void setUnit(Unit unit) {
		this.unit = unit;
	}

	public boolean isThreat() {
		return threat;
	}

	public void setThreat(boolean threat) {
		this.threat = threat;
	}

	
}
