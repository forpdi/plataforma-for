/** O calendário grava a escolha no próprio campo, antes de o formulário ser enviado. Aqui ela pode ser desfeita. */
export function changeDate(fieldDef, value) {
	if (!("savedValue" in fieldDef)) {
		fieldDef.savedValue = fieldDef.value;
	}
	fieldDef.value = value;
}

/** Ao cancelar a edição, volta às datas gravadas. */
export function discardDates(fields) {
	fields.filter(field => "savedValue" in field).forEach(field => {
		field.value = field.savedValue;
		delete field.savedValue;
	});
}
