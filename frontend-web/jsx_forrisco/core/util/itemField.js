/** Regras dos campos de itens, comuns às telas de política e de plano de risco. */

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
