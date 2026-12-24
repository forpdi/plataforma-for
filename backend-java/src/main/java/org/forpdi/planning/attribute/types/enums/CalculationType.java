package org.forpdi.planning.attribute.types.enums;

import java.io.Serializable;

import org.forpdi.system.factory.CalculationEnumConverter;

import com.google.gson.annotations.JsonAdapter;

/** As telas e os arquivos exportados usam o número, e não o nome. */
@JsonAdapter(CalculationEnumConverter.class)
public enum CalculationType implements Serializable{
	NORMAL_AVG(0), WEIGHTED_AVG(1), SUM(2);
	private final Integer value;
	
	private CalculationType(Integer value) {
		this.value = value;
	}
	
	public Integer getValue(){
		return value;
	}
}
