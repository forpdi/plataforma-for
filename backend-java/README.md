# Backend

A instalação está no [README da raiz](../README.md).

Para construir só a imagem do backend: `docker build -t platfor-backend .`

O contêiner precisa de um MySQL 8.4 e das variáveis `DB_HOST` e `DB_PASSWORD`. Não publique a porta 8080: o acesso deve passar pelo Apache do frontend.
