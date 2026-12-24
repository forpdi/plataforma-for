import React from "react";
import Messages from "forpdi/jsx/core/util/Messages.jsx";

const isBlank = value => value === null || value === undefined || value === "";

/**
 * Opção com o valor gravado, quando ele não está entre os disponíveis. Sem ela, o navegador mostraria
 * a primeira opção da lista, e salvar trocaria o valor sem avisar.
 */
export default function currentOption(value, available, label = value, disabled = false) {
	return isBlank(value) || available.some(option => String(option) === String(value)) ? null
		: <option key="current" value={value} title={label} disabled={disabled}>{label}</option>;
}

/** Responsável que saiu da instituição, ou que ainda não foi escolhido. */
export function currentResponsible(fieldDef) {
	return fieldDef.value === null || fieldDef.value === ""
		? (fieldDef.disabled ? null : <option key="none" value="">{Messages.get("label.select")}</option>)
		: currentOption(fieldDef.value, (fieldDef.users || []).map(user => user.id), Messages.get("label.userNotInList"));
}

/** Plano de metas escolhido, ou a opção de escolher um: sem ela, salvar gravaria o primeiro da lista. */
export function currentPlan(fieldDef) {
	return isBlank(fieldDef.value) ? <option key="none" value="">{Messages.get("label.select")}</option>
		: currentOption(fieldDef.value, fieldDef.selectPlans.map(plan => plan.id), Messages.get("label.valueNotInList"));
}
