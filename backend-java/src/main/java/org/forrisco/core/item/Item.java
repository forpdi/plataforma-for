package org.forrisco.core.item;

import java.util.List;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

import org.forrisco.core.policy.Policy;

import br.com.caelum.vraptor.boilerplate.SimpleLogicalDeletableEntity;
import br.com.caelum.vraptor.serialization.SkipSerialization;

/**
 * @author Matheus Nascimento
 * 
 */
@Entity(name = Item.TABLE)
@Table(name = Item.TABLE)

public class Item extends SimpleLogicalDeletableEntity {
	public static final String TABLE = "frisco_item";
	private static final long serialVersionUID = 1L;

	@Column(nullable = false, length=400)
	private String name;
	
	@Column(nullable = true, length=10000)
	private String description;

	@SkipSerialization
	@ManyToOne(targetEntity=Policy.class, optional=false, fetch=FetchType.EAGER)
	private Policy policy;
	
	@Transient
	private List<FieldItem> fieldItem;

	public List<FieldItem> getFieldItem() {
		return fieldItem;
	}

	public void setFieldItem(List<FieldItem> fieldItem) {
		this.fieldItem = fieldItem;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getDescription() {
		return description;
	}

	public void setDescription(String description) {
		this.description = description;
	}

	public Policy getPolicy() {
		return policy;
	}

	public void setPolicy(Policy policy) {
		this.policy = policy;
	}

}