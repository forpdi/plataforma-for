import React from "react";

/**
 * Ao passar de um registro para outro pela mesma rota, o React reaproveitaria a tela: o que foi digitado ou lido
 * do primeiro continuaria nela, e salvar gravaria isso no segundo. Com a chave, cada registro abre uma tela nova.
 * As telas que contêm outras, como as listas e as árvores, continuam as mesmas.
 */
export default function createElement(Component, props) {
	return React.createElement(Component, props.route.childRoutes ? props : { ...props, key: props.location.pathname });
}
