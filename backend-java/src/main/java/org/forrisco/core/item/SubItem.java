package org.forrisco.core.item;

import java.util.List;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

import br.com.caelum.vraptor.boilerplate.SimpleLogicalDeletableEntity;


/**
 * @author Matheus Nascimento
 * 
 */
@Entity(name = SubItem.TABLE)
@Table(name = SubItem.TABLE)

public class SubItem extends SimpleLogicalDeletableEntity {
	public static final String TABLE = "frisco_subitem";
	private static final long serialVersionUID = 1L;

	@Column(nullable = false, length=255)
	private String name;

	@Column(nullable = true, length=4000)
	private String description;

	@ManyToOne(targetEntity=Item.class, optional=false, fetch=FetchType.EAGER)
	private Item item;
	
	@Transient
	private List<FieldSubItem> fieldSubItem;
	
	@Transient
	private Long itemId;
	
	
	public Long getItemId() {
		return itemId;
	}

	public void setItemId(Long itemId) {
		this.itemId = itemId;
	}

	public List<FieldSubItem> getFieldSubItem() {
		return fieldSubItem;
	}

	public void setFieldSubItem(List<FieldSubItem> fieldSubItem) {
		this.fieldSubItem = fieldSubItem;
	}

	@Transient
	private String value;
	
	public String getValue() {
		return value;
	}

	public void setValue(String value) {
		this.value = value;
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

	public Item getItem() {
		return item;
	}

	public void setItem(Item item) {
		this.item = item;
	}
	
}