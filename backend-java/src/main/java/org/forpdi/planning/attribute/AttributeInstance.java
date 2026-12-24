package org.forpdi.planning.attribute;

import java.util.Date;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Index;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;
import jakarta.persistence.Transient;
import jakarta.persistence.UniqueConstraint;

import org.forpdi.planning.structure.StructureLevelInstance;

import br.com.caelum.vraptor.boilerplate.SimpleLogicalDeletableEntity;
import br.com.caelum.vraptor.serialization.SkipSerialization;

/**
 * @author Rodrigo de Freitas Santos
 * 
 */
@Entity(name = AttributeInstance.TABLE)
@Table(name = AttributeInstance.TABLE, uniqueConstraints = @UniqueConstraint(columnNames = { "id" }), indexes = {
		@Index(columnList = "attribute_id,levelInstance_id") })
public class AttributeInstance extends SimpleLogicalDeletableEntity {
	public static final String TABLE = "fpdi_attribute_instance";
	private static final long serialVersionUID = 1L;

	@Column(nullable = true, length = 4000)
	private String value;

	@Column(nullable = true)
	private Double valueAsNumber;

	@Temporal(TemporalType.TIMESTAMP)
	@Column(nullable = true)
	private Date valueAsDate;

	@Temporal(TemporalType.TIMESTAMP)
	@Column(nullable = false)
	private Date creation = new Date();

	@SkipSerialization
	@ManyToOne(targetEntity = Attribute.class, optional = false, fetch = FetchType.EAGER)
	private Attribute attribute;

	@SkipSerialization
	@ManyToOne(targetEntity = StructureLevelInstance.class, optional = false, fetch = FetchType.EAGER)
	private StructureLevelInstance levelInstance;
	
	@Transient
	private String formattedValue;
	
	@Transient
	private Long exportAttributeId;

	@Transient
	private Long exportStructureLevelInstanceId;

	/** E-mail da pessoa indicada em um campo de responsável: o id só vale no sistema de origem. */
	@Transient
	private String exportResponsibleMail;

	public String getFormattedValue() {
		return formattedValue;
	}

	public void setFormattedValue(String formattedValue) {
		this.formattedValue = formattedValue;
	}

	public String getValue() {
		return value;
	}

	public void setValue(String value) {
		this.value = value;
	}

	public Double getValueAsNumber() {
		return valueAsNumber;
	}

	public void setValueAsNumber(Double valueAsNumber) {
		this.valueAsNumber = valueAsNumber;
	}

	/** Uma cópia para exibição. Trocar o texto do próprio registro o gravaria formatado, como "1.000", na transação seguinte. */
	public AttributeInstance display(String value) {
		AttributeInstance copy = new AttributeInstance();
		copy.setId(this.getId());
		copy.setDeleted(this.isDeleted());
		copy.value = value;
		copy.valueAsNumber = this.valueAsNumber;
		copy.valueAsDate = this.valueAsDate;
		copy.creation = this.creation;
		copy.attribute = this.attribute;
		copy.levelInstance = this.levelInstance;
		copy.formattedValue = this.formattedValue;
		return copy;
	}

	public Date getValueAsDate() {
		return valueAsDate;
	}

	public void setValueAsDate(Date valueAsDate) {
		this.valueAsDate = valueAsDate;
	}

	public Date getCreation() {
		return creation;
	}

	public void setCreation(Date creation) {
		this.creation = creation;
	}

	public Attribute getAttribute() {
		return attribute;
	}

	public void setAttribute(Attribute attribute) {
		this.attribute = attribute;
	}

	public StructureLevelInstance getLevelInstance() {
		return levelInstance;
	}

	public void setLevelInstance(StructureLevelInstance levelInstance) {
		this.levelInstance = levelInstance;
	}

	@Override
	public String toString() {
		return "AttributeInstance [value=" + value + ", valueAsNumber=" + valueAsNumber + ", valueAsDate=" + valueAsDate
				+ ", creation=" + creation + ", attribute=" + attribute.getId() + ", levelInstance=" + levelInstance.getName()
				+ ", formattedValue=" + formattedValue + "]";
	}

	public Long getExportAttributeId() {
		return exportAttributeId;
	}

	public void setExportAttributeId(Long exportAttributeId) {
		this.exportAttributeId = exportAttributeId;
	}

	public Long getExportStructureLevelInstanceId() {
		return exportStructureLevelInstanceId;
	}

	public void setExportStructureLevelInstanceId(Long exportStructureLevelInstanceId) {
		this.exportStructureLevelInstanceId = exportStructureLevelInstanceId;
	}

	public String getExportResponsibleMail() {
		return exportResponsibleMail;
	}

	public void setExportResponsibleMail(String exportResponsibleMail) {
		this.exportResponsibleMail = exportResponsibleMail;
	}
}
