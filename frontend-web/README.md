# Frontend

A instalação está no [README da raiz](../README.md).

Para construir só a imagem do frontend: `docker build -t platfor-front .`

O Apache da imagem atende na porta 8080 e encaminha `/plataforma-for/` para o contêiner `forpdi-backend`.
