export const ERRO_SEM_MENSAGEM = "Não foi possível concluir sua ação. Tente novamente mais tarde.";

/**
 * As telas leem a mensagem do erro em responseJSON ou em responseText, que não a têm quando quem responde é o proxy ou
 * o servidor de aplicação, como durante uma atualização, nem quando a conexão cai.
 */
export function explainErrors(jQuery) {
	jQuery.ajaxPrefilter((options, original, xhr) => {
		xhr.fail(() => {
			if (!xhr.responseJSON) {
				xhr.responseJSON = { success: false, message: ERRO_SEM_MENSAGEM };
				xhr.responseText = JSON.stringify(xhr.responseJSON);
			}
		});
	});
}
