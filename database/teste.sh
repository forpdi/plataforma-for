#!/bin/bash
# Confere a conversão do banco das versões anteriores, com um MySQL 5.7 de verdade. Execute com: bash database/teste.sh
# Só cria e remove contêineres, volumes e uma imagem com o prefixo forpdi-teste-banco.
set -euo pipefail
cd "$(dirname "$0")"

NOME=forpdi-teste-banco
SEM_NOME=$(printf %s "$NOME" | sha256sum | cut -d' ' -f1) # o Docker dá aos volumes sem nome 64 dígitos hexadecimais
MYSQL57=$(sed -n 's/^FROM .*\(mysql:5.7[^ ]*\) AS mysql57$/\1/p' Dockerfile)
antigo=$SEM_NOME

limpa() {
	docker rm -f $NOME $NOME-57 > /dev/null 2>&1 || true
	docker rm -f $NOME-segura > /dev/null 2>&1 || true
	docker network rm $NOME > /dev/null 2>&1 || true
	docker volume rm $SEM_NOME $NOME-antigo $NOME-novo $NOME-segredos > /dev/null 2>&1 || true
}
trap 'limpa; docker rmi $NOME > /dev/null 2>&1 || true' EXIT
ok() { echo "ok: $1"; }
erro() { echo "FALHOU: $1"; docker logs --tail 30 $NOME 2>&1 || true; exit 1; }

# Abre o volume antigo no MySQL 5.7 e executa o comando.
no57() {
	docker run -d --name $NOME-57 -e MYSQL_ROOT_PASSWORD=docker12345 -e MYSQL_DATABASE=plataformafor -v "$antigo:/var/lib/mysql" "$MYSQL57" > /dev/null
	local i
	for i in $(seq 90); do
		docker exec $NOME-57 mysql -h127.0.0.1 -uroot -pdocker12345 -e 'SELECT 1' > /dev/null 2>&1 && break
		sleep 1
	done
	docker exec -i $NOME-57 mysql -h127.0.0.1 -uroot -pdocker12345 --default-character-set=utf8 plataformafor <<< "$1" > /dev/null 2>&1 || erro "o MySQL 5.7 não executou: $1"
	docker stop $NOME-57 > /dev/null
	docker rm $NOME-57 > /dev/null
}
# Como o "docker compose run", os comandos não recebem o volume sem nome do serviço.
roda() {
	local volume=(-v "$antigo:/var/lib/mysql")
	[ "$1" = mysqld ] || [ "$antigo" != $SEM_NOME ] || volume=()
	docker run "${@:2}" "${volume[@]}" -v $NOME-novo:/var/lib/forpdi-banco -v $NOME-segredos:/var/lib/forpdi-segredos $NOME $1
}
inicia() {
	docker rm -f $NOME > /dev/null 2>&1 || true
	roda mysqld -d --name $NOME "$@" > /dev/null
	espera
}
espera() {
	local i
	for i in $(seq 180); do
		docker exec $NOME mysqladmin ping -h127.0.0.1 > /dev/null 2>&1 && return
		[ "$(docker inspect -f '{{.State.Running}}' $NOME)" = true ] || return 1
		sleep 1
	done
	return 1
}
le() { docker exec $NOME sh -c 'mysql -h127.0.0.1 -uforpdi -p"$(cat /var/lib/forpdi-segredos/banco)" --default-character-set=utf8mb4 -N -e "SELECT name FROM plataformafor.fpdi_user WHERE id = 1" 2> /dev/null'; }
confere() { [ "$(le)" = "$1" ] || erro "$2: esperava '$1' e achou '$(le)'"; ok "$2"; }
prepara() { limpa; no57 "CREATE TABLE fpdi_user (id INT PRIMARY KEY, name VARCHAR(50)) CHARSET=latin1; INSERT INTO fpdi_user VALUES (1, 'Conceição');"; }

docker build -q -t $NOME . > /dev/null
limpa

for antigo in $SEM_NOME $NOME-antigo; do
	echo "== volume antigo: $antigo"
	prepara
	inicia || erro "não iniciou"
	confere "Conceição" "traz os dados com os acentos"
	docker exec $NOME mysql -uroot -pdocker12345 -e "SELECT 1" > /dev/null 2>&1 || erro "o root perdeu a senha antiga"
	ok "mantém a senha publicada do root, só dentro do contêiner"
	! docker top $NOME | grep /opt/mysql57 > /dev/null || erro "o MySQL 5.7 continua aberto, com a cópia dos dados no disco"
	ok "encerra o MySQL 5.7"
	docker exec $NOME sh -c 'mysql -h127.0.0.1 -uforpdi -p"$(cat /var/lib/forpdi-segredos/banco)" --default-character-set=utf8mb4 -e "UPDATE plataformafor.fpdi_user SET name = \"≥ 1\""' 2> /dev/null
	docker restart $NOME > /dev/null
	espera || erro "não reiniciou"
	confere "≥ 1" "mantém os dados e aceita símbolos depois de reiniciar"
	docker volume rm $NOME-segredos > /dev/null 2>&1 || { docker rm -f $NOME > /dev/null; docker volume rm $NOME-segredos > /dev/null; }
	inicia -e "DB_PASSWORD=a'b\\c d" || erro "não iniciou com outra senha"
	confere "≥ 1" "aceita outra senha"

	docker rm -f $NOME > /dev/null
	no57 "SELECT 1;"
	inicia || erro "parou sem a versão antiga ter gravado"
	confere "≥ 1" "segue sozinho se a versão antiga só foi aberta"
	docker rm -f $NOME > /dev/null
	no57 "UPDATE fpdi_user SET name = 'Gravado na volta';"
	! inicia || erro "ignorou o que a versão antiga gravou"
	docker logs $NOME 2>&1 | grep "usar-banco-antigo" > /dev/null || erro "não disse como escolher"
	ok "para se a versão antiga gravou"
	docker start $NOME > /dev/null
	! espera || erro "iniciou sem a escolha"
	[ "$(docker logs $NOME 2>&1 | grep -c "Conferindo")" = 1 ] || erro "leu os dados antigos de novo ao reiniciar"
	ok "não lê os dados antigos de novo a cada reinício"
	roda manter-banco-atual --rm > /dev/null
	inicia || erro "não iniciou depois de manter-banco-atual"
	confere "≥ 1" "manter-banco-atual"
	docker rm -f $NOME > /dev/null
	no57 "UPDATE fpdi_user SET name = 'Outra volta';"
	roda usar-banco-antigo --rm > /dev/null
	roda manter-banco-atual --rm > /dev/null
	inicia || erro "não iniciou depois de desfazer usar-banco-antigo"
	confere "≥ 1" "manter-banco-atual desfaz usar-banco-antigo"
	docker rm -f $NOME > /dev/null
	roda usar-banco-antigo --rm > /dev/null
	inicia || erro "não iniciou depois de usar-banco-antigo"
	confere "Outra volta" "usar-banco-antigo"
done

echo "== interrompido no meio"
antigo=$SEM_NOME
prepara
roda mysqld -d --name $NOME > /dev/null
until docker logs $NOME 2>&1 | grep "Gravando os dados" > /dev/null; do sleep 0.2; done
docker kill $NOME > /dev/null
docker start $NOME > /dev/null
espera || erro "não retomou"
confere "Conceição" "recomeça depois de interrompido"

docker rm -f $NOME > /dev/null
no57 "UPDATE fpdi_user SET name = 'Outra volta';"
roda usar-banco-antigo --rm > /dev/null
inicia || erro "não iniciou depois de usar-banco-antigo"
docker rm -f $NOME > /dev/null
docker run --rm -v $NOME-novo:/v --entrypoint rm $NOME /v/pronto # como se a leitura tivesse sido interrompida
roda usar-banco-antigo --rm > /dev/null
roda manter-banco-atual --rm > /dev/null
inicia || erro "não iniciou depois de desistir do banco antigo"
confere "Conceição" "manter-banco-atual devolve o banco completo, não o interrompido"

echo "== senha própria do root"
prepara
no57 "ALTER USER 'root'@'localhost' IDENTIFIED BY 'outra', 'root'@'%' IDENTIFIED BY 'outra';"
inicia || erro "não iniciou"
docker logs $NOME 2>&1 | grep "/var/lib/forpdi-banco/senha-root" > /dev/null || erro "não disse onde está a senha nova do root"
docker exec $NOME sh -c 'mysql -uroot -p"$(cat /var/lib/forpdi-banco/senha-root)" -e "SELECT 1"' > /dev/null 2>&1 || erro "a senha nova do root não funciona"
ok "diz onde está a senha nova do root"

echo "== comando com o sistema no ar"
prepara
docker network create $NOME > /dev/null
inicia --network $NOME --network-alias forpdi-database || erro "não iniciou"
! roda usar-banco-antigo --rm --network $NOME > /dev/null 2>&1 || erro "trocou os dados de um banco no ar"
confere "Conceição" "recusa trocar o banco com o sistema no ar"

echo "== pouco espaço"
prepara
tamanho=$(docker run --rm -v $antigo:/v --entrypoint du $NOME -sm /v | cut -f1)
docker volume create --opt type=tmpfs --opt device=tmpfs --opt o=size=$((tamanho * 3 + 100))m $NOME-novo > /dev/null
docker run -d --name $NOME-segura -v $NOME-novo:/v --entrypoint sleep $NOME infinity > /dev/null # mantém o conteúdo
inicia || erro "não iniciou"
docker rm -f $NOME > /dev/null
no57 "SELECT 1;"
! inicia || erro "o espaço deveria ter faltado"
docker logs $NOME 2>&1 | grep "manter-banco-atual" > /dev/null || erro "não disse como seguir sem espaço"
ok "diz como seguir se faltar espaço para conferir o banco antigo"
roda usar-banco-antigo --rm > /dev/null
! inicia || erro "aceitou usar o banco antigo sem espaço para ele"
roda manter-banco-atual --rm > /dev/null
inicia || erro "não iniciou depois de manter-banco-atual"
confere "Conceição" "segue sem espaço para conferir"

echo "== instalação nova"
limpa
inicia -e "DB_PASSWORD=a'b\\c d" || erro "não iniciou com aspas na senha"
ok "aceita qualquer senha"
[ -z "$(docker exec $NOME ls -A /var/lib/mysql)" ] || erro "deixou arquivos no volume antigo"
docker rm -f $NOME > /dev/null
roda usar-banco-antigo --rm > /dev/null
! inicia || erro "aceitou usar um banco antigo que não existe"
roda manter-banco-atual --rm > /dev/null
inicia || erro "não iniciou depois de desistir do banco antigo"
docker rm -f $NOME > /dev/null
ok "recusa um banco antigo que não existe"
no57 "SELECT 1;"
ok "a versão antiga ainda inicia no volume dela"
echo "Tudo certo."
