package org.forrisco.risk;

import java.util.Date;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

import org.forpdi.core.user.User;

import br.com.caelum.vraptor.boilerplate.SimpleLogicalDeletableEntity;

/**
 * @author Matheus Nascimento
 * 
 */
@Entity(name = Monitor.TABLE)
@Table(name = Monitor.TABLE)

public class Monitor extends SimpleLogicalDeletableEntity {
	public static final String TABLE = "frisco_monitor";
	private static final long serialVersionUID = 1L;

	@ManyToOne(targetEntity=User.class, optional=false, fetch=FetchType.EAGER)
	private User user;

	//@SkipSerialization
	@ManyToOne(targetEntity=Risk.class, optional=false, fetch=FetchType.EAGER)
	private Risk risk;

	@Column(nullable=false, length=4000)
	private String report;

	@Column(nullable=false, length=40)
	private String probability;

	@Column(nullable=false, length=40)
	private String impact;

	@Column(nullable=false)
	private Date begin;
	
	@Transient
	private Long riskId;
	
	@Transient
	private Long unitId;
	
	public Monitor() {
	}

	public Monitor(Monitor monit) {
		this.begin= monit.getBegin();
		this.impact= monit.getImpact();
		this.probability= monit.getProbability();
		this.report= monit.getReport();
		this.user= monit.getUser();
	}

	public Date getBegin() {
		return begin;
	}

	public void setBegin(Date begin) {
		this.begin = begin;
	}

	public User getUser() {
		return user;
	}

	public void setUser(User user) {
		this.user = user;
	}

	public Risk getRisk() {
		return risk;
	}

	public void setRisk(Risk risk) {
		this.risk = risk;
	}

	public String getReport() {
		return report;
	}

	public void setReport(String report) {
		this.report = report;
	}

	public String getProbability() {
		return probability;
	}

	public void setProbability(String probability) {
		this.probability = probability;
	}

	public String getImpact() {
		return impact;
	}

	public void setImpact(String impact) {
		this.impact = impact;
	}

	public Long getUnitId() {
		return unitId;
	}

	public void setUnitId(Long unitId) {
		this.unitId = unitId;
	}

	public Long getRiskId() {
		return riskId;
	}

	public void setRiskId(Long riskId) {
		this.riskId = riskId;
	}
}