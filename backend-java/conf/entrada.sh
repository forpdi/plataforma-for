#!/bin/bash
# Prepara a senha do banco e a pasta dos arquivos e inicia o WildFly.
set -euo pipefail

VOLUME=/var/lib/forpdi
ANTERIOR=/var/forpdi
SEGREDO=/var/lib/forpdi-segredos/banco

falha() { echo "[arquivos] ERRO: $*" >&2; exit 1; }
montado() { awk -v pasta="$1" '$5 == pasta { print $4 }' /proc/self/mountinfo; }

# "docker compose down" descarta de vista os volumes sem nome, que as versões anteriores usavam: os arquivos são copiados
# deles. Os de um volume ou de uma pasta escolhidos por quem instalou ficam onde estão, com os backups que houver.
pasta=$ANTERIOR
if [ -n "$(montado $VOLUME)" ]; then
	if [ -e $VOLUME/completo ] || [ -z "$(montado $ANTERIOR)" ] || montado $ANTERIOR | grep -qE '/[0-9a-f]{64}/_data$'; then
		pasta=$VOLUME
	fi
fi
if [ $pasta = $VOLUME ]; then
	agora=$(mktemp)
	if [ ! -e $VOLUME/completo ]; then
		cp -r --preserve=mode,timestamps $ANTERIOR/. $VOLUME/ || falha "não foi possível copiar os arquivos de $ANTERIOR."
	else # os que a versão antiga gravou, se voltou a ser usada
		(cd $ANTERIOR && find . -type f -newer $VOLUME/completo -exec cp --parents --preserve=mode,timestamps -t $VOLUME/ {} +) \
			|| falha "não foi possível copiar os arquivos que a versão anterior gravou em $ANTERIOR."
	fi
	touch -r "$agora" $VOLUME/completo
	rm "$agora"
fi
export STORE_FILES="${STORE_FILES:-$pasta/files}" STORE_PDFS="${STORE_PDFS:-$pasta/pdfs}"
mkdir -p "$STORE_FILES" "$STORE_PDFS" || echo "[arquivos] Sem permissão para gravar em $pasta: os anexos novos serão recusados." >&2

# Sem o segredo, o docker-compose.yml é o de uma versão anterior: valem o usuário e a senha dela, que estão no WAR.
if [ -s $SEGREDO ]; then
	DB_USERNAME=forpdi
	DB_PASSWORD=$(cat $SEGREDO)
	export DB_USERNAME DB_PASSWORD
fi

exec /__cacert_entrypoint.sh "$@"
