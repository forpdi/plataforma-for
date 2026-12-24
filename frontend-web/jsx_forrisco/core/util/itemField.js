/** Regras dos campos de itens, comuns às telas de política e de plano de risco. */

let last = 0;

/**
 * Identidade do campo na tela. Se a chave fosse a posição, ao excluir um campo o React passaria o
 * que foi digitado ou enviado nele para o campo seguinte.
 */
export function fieldKey(field) {
	field.key = field.key || "campo-" + ++last;
	return field.key;
}

/**
 * Conteúdo de um campo depois de confirmada a edição.
 *
 * @param field     o campo antes da edição: isText, description e fileLink
 * @param edited    o que está na tela: isText, name e description
 * @param uploaded  o arquivo enviado nesta edição, ou null
 * @return isText, description e fileLink, ou null se o campo é de anexo e não há arquivo
 */
export function editedField(field, edited, uploaded) {
	if (edited.isText) {
		return { isText: true, description: edited.description, fileLink: null };
	}
	const file = uploaded || (field.isText ? {} : field);
	return file.fileLink
		? { isText: false, description: file.description || edited.name, fileLink: file.fileLink }
		: null;
}

/** As stores disparam o mesmo evento no sucesso e no erro: devolve a mensagem de erro, ou null. */
export function saveError(response, fallback) {
	if (response && response.data && response.data.id) {
		return null;
	}
	return (response && response.responseJSON && response.responseJSON.message) || fallback;
}
