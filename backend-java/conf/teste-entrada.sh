#!/bin/bash
# Confere onde o sistema guarda os arquivos, com cada tipo de volume. Execute com: bash backend-java/conf/teste-entrada.sh
# Só cria e remove um contêiner e volumes com o prefixo forpdi-teste-arquivos.
set -euo pipefail
cd "$(dirname "$0")"

NOME=forpdi-teste-arquivos
SEM_NOME=$(printf %s "$NOME" | sha256sum | cut -d' ' -f1) # o Docker dá aos volumes sem nome 64 dígitos hexadecimais
IMAGEM=$(sed -n 's/^FROM \(quay.io[^ ]*\)$/\1/p' ../Dockerfile)

limpa() {
	docker rm -f $NOME-segura > /dev/null 2>&1 || true
	docker volume rm $SEM_NOME $NOME-proprio $NOME-novo > /dev/null 2>&1 || true
}
trap limpa EXIT
erro() { echo "FALHOU: $1"; exit 1; }
usa() { docker run --rm -u 0 "${@:2}" "$IMAGEM" sh -c "$1"; }
pasta() { docker run --rm -u 0 -v "$PWD/entrada.sh:/entrada.sh:ro" --entrypoint /entrada.sh "$@" "$IMAGEM" printenv STORE_FILES; }
confere() { [ "$2" = "$3" ] || erro "$1: esperava '$2' e achou '$3'"; echo "ok: $1"; }

limpa
usa "mkdir -p /v/files && echo um > '/v/files/com espaço.pdf'" -v $SEM_NOME:/v
confere "compose antigo" /var/forpdi/files "$(pasta -v $SEM_NOME:/var/forpdi)"
confere "compose novo" /var/lib/forpdi/files "$(pasta -v $SEM_NOME:/var/forpdi -v $NOME-novo:/var/lib/forpdi)"
confere "traz os arquivos do volume sem nome" um "$(usa "cat '/v/files/com espaço.pdf'" -v $NOME-novo:/v)"
sleep 1
usa "echo dois > '/a/files/depois da volta.pdf'; echo novo > '/n/files/com espaço.pdf'" -v $SEM_NOME:/a -v $NOME-novo:/n
pasta -v $SEM_NOME:/var/forpdi -v $NOME-novo:/var/lib/forpdi > /dev/null
confere "traz o que a versão antiga gravou depois" dois "$(usa "cat '/v/files/depois da volta.pdf'" -v $NOME-novo:/v)"
confere "não desfaz o que a versão nova gravou" novo "$(usa "cat '/v/files/com espaço.pdf'" -v $NOME-novo:/v)"
docker volume rm $NOME-novo > /dev/null
confere "volume próprio, mesmo vazio" /var/forpdi/files "$(pasta -v $NOME-proprio:/var/forpdi -v $NOME-novo:/var/lib/forpdi)"

usa "head -c 3000000 /dev/zero > /v/files/grande.pdf" -v $SEM_NOME:/v
! pasta -v $SEM_NOME:/var/forpdi --tmpfs /var/lib/forpdi:size=1m > /dev/null 2>&1 || erro "iniciou sem conseguir copiar tudo"
echo "ok: não inicia se faltar espaço"
usa "rm /v/files/grande.pdf" -v $SEM_NOME:/v
docker volume rm $NOME-novo > /dev/null
docker volume create --opt type=tmpfs --opt device=tmpfs --opt o=size=1m $NOME-novo > /dev/null
docker run -d --name $NOME-segura -v $NOME-novo:/v --entrypoint sleep "$IMAGEM" infinity > /dev/null # mantém o conteúdo
pasta -v $SEM_NOME:/var/forpdi -v $NOME-novo:/var/lib/forpdi > /dev/null
sleep 1
usa "head -c 3000000 /dev/zero > /v/files/grande.pdf" -v $SEM_NOME:/v
! pasta -v $SEM_NOME:/var/forpdi -v $NOME-novo:/var/lib/forpdi > /dev/null 2>&1 || erro "iniciou sem o que a versão antiga gravou depois"
echo "ok: não inicia se faltar espaço para o que a versão antiga gravou depois"
echo "Tudo certo."
