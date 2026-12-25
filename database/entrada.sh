#!/bin/bash
# Prepara a senha e os dados e inicia o MySQL. Na primeira vez, traz os dados da versão anterior do volume antigo
# (/var/lib/mysql), que continua servindo para voltar atrás. Se algo falhar no meio, a próxima inicialização recomeça.
# Se a versão antiga voltar a ser usada depois disso, os dois bancos passam a ter dados próprios: o sistema para e pede
# para escolher um deles com os comandos usar-banco-antigo e manter-banco-atual. O outro fica guardado.
set -euo pipefail

VOLUME=/var/lib/forpdi-banco
ANTERIOR=/var/lib/mysql
SEGREDO=/var/lib/forpdi-segredos/banco
SOCKET57=/tmp/mysql57.sock
MYSQL_USER=forpdi

aviso() { echo "[banco] $*"; }
falha() { echo "[banco] ERRO: $*" >&2; exit 1; }

case "${1:-}" in
	mysqld | usar-banco-antigo | manter-banco-atual) ;;
	*) exec docker-entrypoint.sh "$@" ;;
esac

# "docker compose down" descarta de vista os volumes sem nome, que as versões anteriores usavam: os dados saem deles. Os
# de um volume ou de uma pasta escolhidos por quem instalou ficam onde estão, com as rotinas de backup que houver.
montado() { awk -v pasta="$1" '$5 == pasta { print $4 }' /proc/self/mountinfo; }

if [ ! -e $VOLUME/anterior.sha256 ] && [ -n "$(montado $ANTERIOR)" ] && ! montado $ANTERIOR | grep -qE '/[0-9a-f]{64}/_data$'; then
	VOLUME=$ANTERIOR/plataforma-for
	mkdir -p $VOLUME
fi
[ -n "$(montado ${VOLUME%/plataforma-for})" ] || falha "monte um volume em $VOLUME. Sem ele, os dados se perderiam."
DADOS=$VOLUME/dados
COPIA=$VOLUME/copia
PRONTO=$DADOS/forpdi-pronto # dentro da pasta, para ir com ela: sem ele, os dados são o resto de uma leitura interrompida
MARCA=$VOLUME/anterior.sha256
CONTEUDO=$VOLUME/conteudo.sha256
CONFERIDA=$VOLUME/conferida.sha256
MANTER=$VOLUME/manter
USAR=$VOLUME/usar-antigo
USUARIO=/var/lib/mysql-files/usuario.sql
DESISTIR="'docker compose stop', 'docker compose run --rm forpdi-database manter-banco-atual' e 'docker compose up -d'"
export FORPDI_VOLUME=$VOLUME FORPDI_USUARIO=$USUARIO FORPDI_PRONTO=$PRONTO

# O banco desta versão que deu lugar ao antigo por último.
guardado() { find $VOLUME -maxdepth 1 -name 'dados-ate-*' | sort | tail -1; }

# Muda quando a versão antiga grava no volume: o começo do ibdata1 e os pontos de controle do InnoDB.
marca() {
	[ ! -f $ANTERIOR/ibdata1 ] || { head -qc 1M $ANTERIOR/ibdata1 && { head -qc 8K $ANTERIOR/ib_logfile[01] 2> /dev/null || true; }; } | sha256sum
}

# Trocar os dados de um banco no ar deixaria o sistema com as tabelas de outro.
if [ "$1" != mysqld ] && mysqladmin --no-defaults --connect-timeout=3 --host=forpdi-database ping > /dev/null 2>&1; then
	falha "o sistema está no ar. Rode antes 'docker compose stop'."
fi

mysql57() {
	local programa=$1
	shift
	gosu mysql /opt/mysql57/lib/ld-linux-x86-64.so.2 --library-path /opt/mysql57/lib "/opt/mysql57/$programa" --no-defaults "$@"
}

consulta57() { mysql --no-defaults --socket=$SOCKET57 --skip-column-names --batch --execute="$1"; }

tamanho_antigo() { du -sm --exclude=plataforma-for "$ANTERIOR" | cut -f1; }

# Quando há um banco desta versão para onde voltar.
como_desistir() { [ ! -e $USAR ] && [ -z "$(guardado)" ] || echo " Para ficar com o banco desta versão, desista com $DESISTIR."; }

# Recebe quantas vezes o tamanho do banco antigo precisa caber.
confere_espaco() {
	local falta
	falta=$(($(tamanho_antigo) * $1 - $(df -Pm "$VOLUME" | awk 'NR == 2 { print $4 }')))
	[ $falta -lt 0 ] || falha "faltam $falta MB livres para trazer os dados da versão anterior. Libere espaço e rode 'docker compose stop' e 'docker compose up -d'. Não use 'docker compose down'.$(como_desistir)"
}

# Lê os dados do MySQL 5.7 em uma cópia, porque abri-los já os altera.
exporta57() {
	local banco pid
	confere_espaco 3
	aviso "Lendo os dados da versão anterior ($(tamanho_antigo) MB). Os arquivos do MySQL 5.7 não são alterados."
	mkdir "$COPIA"
	tar -C "$ANTERIOR" --exclude=./plataforma-for -cf - . | tar -C "$COPIA" -xf -
	chown -R mysql:mysql "$COPIA"
	rm -f $SOCKET57 $SOCKET57.lock # sobram se o contêiner foi interrompido
	mysql57 mysqld --datadir="$COPIA" --socket=$SOCKET57 --pid-file=/tmp/mysql57.pid --lc-messages-dir=/opt/mysql57/share \
		--character-sets-dir=/opt/mysql57/share/charsets --skip-grant-tables --skip-networking --secure-file-priv=NULL \
		--log-error=/tmp/mysql57.log &
	pid=$!
	until mysqladmin --no-defaults --socket=$SOCKET57 ping --silent > /dev/null 2>&1; do
		kill -0 $pid 2> /dev/null || { tail -30 /tmp/mysql57.log >&2; falha "não foi possível abrir os dados da versão anterior.$(como_desistir)"; }
		sleep 1
	done

	banco=$(consulta57 "SELECT table_schema FROM information_schema.tables WHERE table_name = 'fpdi_user'
		ORDER BY table_schema = '$MYSQL_DATABASE' DESC LIMIT 1")
	if [ -n "$banco" ]; then
		# As tabelas antigas eram latin1, que não aceita símbolos como ≥ e →.
		mysql57 mysqldump --socket=$SOCKET57 --character-sets-dir=/opt/mysql57/share/charsets --default-character-set=utf8mb4 \
			--single-transaction --routines --triggers --events --hex-blob --skip-dump-date "$banco" \
			| sed '/^) ENGINE=/s/CHARSET=latin1/CHARSET=utf8mb3/' > $VOLUME/anterior.sql
		tail -1 $VOLUME/anterior.sql | grep -q '^-- Dump completed' || falha "a leitura dos dados anteriores não terminou.$(como_desistir)"
		chown mysql:mysql $VOLUME/anterior.sql
	else
		aviso "O volume antigo não tem as tabelas da Plataforma FOR. O banco começa vazio."
	fi

	mysqladmin --no-defaults --socket=$SOCKET57 shutdown
	wait $pid || true
	rm -rf "$COPIA"
}

# Só anotam a escolha: o "docker compose run" não recebe o volume sem nome do banco antigo.
case "$1" in
	usar-banco-antigo)
		rm -f $MANTER
		touch $USAR
		aviso "O banco antigo será trazido de novo na próxima inicialização. O atual ficará guardado em $VOLUME."
		exit
		;;
	manter-banco-atual)
		if [ ! -e $PRONTO ] && [ -z "$(guardado)" ]; then
			rm -f $USAR
			aviso "Não há um banco desta versão para manter. Se o antigo tinha sido pedido, o pedido foi cancelado."
			exit
		fi
		touch $MANTER
		rm -f $USAR
		aviso "O banco atual continua valendo. O antigo não será alterado."
		exit
		;;
esac

if [ -n "${DB_PASSWORD:-}" ]; then
	senha=$DB_PASSWORD
elif [ -s $SEGREDO ]; then
	senha=$(cat $SEGREDO)
else
	senha=$(openssl rand -hex 24)
fi
# Lida só pelo usuário do contêiner do sistema (jboss, 1000).
(umask 077 && printf %s "$senha" > $SEGREDO.novo)
chown 1000:1000 $SEGREDO.novo
mv $SEGREDO.novo $SEGREDO

chown mysql:mysql $VOLUME
rm -rf "$COPIA" $VOLUME/anterior.sql
if [ -e $MANTER ]; then
	rm -f $USAR
	if [ ! -e $PRONTO ] && [ -n "$(guardado)" ]; then # a leitura do banco antigo não chegou ao fim
		rm -rf "$DADOS"
		mv "$(guardado)" "$DADOS"
		sync
	fi
fi
if [ -e $USAR ]; then
	[ -f $ANTERIOR/ibdata1 ] || falha "não há um banco antigo em $ANTERIOR. Indique o volume dele, como mostra o README, ou desista com $DESISTIR."
	if [ -f $ANTERIOR/mysql.ibd ]; then confere_espaco 1; else confere_espaco 3; fi
	if [ -e $PRONTO ]; then
		mv "$DADOS" "$VOLUME/dados-ate-$(date +%Y-%m-%d-%H%M%S)"
		sync
	fi
	rm -f $USAR
fi
if [ -e $PRONTO ] && [ -f $ANTERIOR/ibdata1 ] && [ ! -e $MANTER ] && [ "$(marca)" != "$(cat $MARCA 2> /dev/null)" ]; then
	# Abrir a versão antiga já muda a marca. Só importa se ela gravou algo.
	if [ -s $CONTEUDO ] && [ ! -f $ANTERIOR/mysql.ibd ] && [ "$(marca)" != "$(cat $CONFERIDA 2> /dev/null)" ]; then
		aviso "A versão antiga foi aberta depois da atualização. Conferindo se ela gravou algo..."
		set +e
		(set -e; exporta57)
		set -e
		if [ -s $VOLUME/anterior.sql ] && sha256sum --status -c $CONTEUDO; then
			touch $MANTER
		elif [ -s $VOLUME/anterior.sql ]; then
			marca > $CONFERIDA # o contêiner reinicia até alguém escolher: não lê tudo de novo a cada vez
		fi
		rm -f $VOLUME/anterior.sql
	fi
fi
if [ -e $PRONTO ] && [ -f $ANTERIOR/ibdata1 ] && [ ! -e $MANTER ] && [ "$(marca)" != "$(cat $MARCA 2> /dev/null)" ]; then
	{
		aviso "A versão antiga foi usada depois que esta foi instalada, e os dois bancos podem ser diferentes. Nada foi apagado."
		aviso "Escolha com qual deles continuar, sem usar 'docker compose down':"
		aviso "1. docker compose stop"
		aviso "2. Com o da versão antiga: docker compose run --rm forpdi-database usar-banco-antigo"
		aviso "   Com o desta versão:     docker compose run --rm forpdi-database manter-banco-atual"
		aviso "3. docker compose up -d"
	} >&2
	exit 1
fi
if [ ! -e $PRONTO ] || [ -e $MANTER ]; then
	marca > $MARCA
	rm -f $MANTER $CONFERIDA
fi
if [ ! -e $PRONTO ]; then
	rm -rf "$DADOS"
	rm -f $CONTEUDO
	if [ -f $ANTERIOR/mysql.ibd ]; then
		confere_espaco 1
		aviso "Copiando os dados do volume antigo, já em uma versão 8 do MySQL."
		mkdir "$DADOS"
		tar -C $ANTERIOR --exclude=./plataforma-for -cf - . | tar -C "$DADOS" -xf -
		sync
		touch $PRONTO
	else
		if [ -d $ANTERIOR/mysql ]; then
			exporta57
			[ ! -s $VOLUME/anterior.sql ] || sha256sum $VOLUME/anterior.sql > $CONTEUDO
		else
			aviso "Banco novo. Se este sistema já tinha dados, veja como recuperá-los no README, em \"Atualização de versões anteriores\"."
		fi
		MYSQL_ROOT_PASSWORD=$(openssl rand -hex 24) # só para criar o banco: veja o usuario.sql
		export MYSQL_ROOT_PASSWORD
	fi
fi

# A senha do sistema vale a cada início, mesmo que tenha mudado no .env ou que o volume dela tenha se perdido. O root não
# tem mais senha, porque a das versões anteriores é pública: entra quem é o root ou o mysql do contêiner. As rotinas de
# backup que ainda informam uma senha continuam funcionando. O root remoto não entra mais: só continua existindo porque
# as visões e os gatilhos que ele tiver criado dependem dele.
escapada=$(printf %s "$senha" | sed "s/[\\\\']/\\\\&/g")
(umask 077 && cat > $USUARIO <<-SQL
	CREATE USER IF NOT EXISTS '$MYSQL_USER'@'%';
	ALTER USER '$MYSQL_USER'@'%' IDENTIFIED BY '$escapada';
	GRANT ALL ON \`$MYSQL_DATABASE\`.* TO '$MYSQL_USER'@'%';
	ALTER USER IF EXISTS 'root'@'localhost' IDENTIFIED WITH auth_socket AS 'mysql';
	CREATE USER IF NOT EXISTS 'root'@'%' IDENTIFIED WITH auth_socket ACCOUNT LOCK;
	GRANT ALL ON \`$MYSQL_DATABASE\`.* TO 'root'@'%';
	UPDATE mysql.user SET account_locked = 'Y' WHERE User = 'root' AND Host <> 'localhost';
	FLUSH PRIVILEGES;
SQL
)
chown mysql:mysql $USUARIO
[ ! -e $PRONTO ] || set -- "$@" --init-file=$USUARIO # em um banco novo, quem o executa é o dados-anteriores.sh

if [ ! -e $PRONTO ] && [ -n "$(guardado)" ]; then
	aviso "Se a leitura do banco antigo falhar, ela recomeça sozinha.$(como_desistir)"
fi

unset MYSQL_ROOT_PASSWORD_FILE # a imagem não aceita os dois, e o root não tem mais senha
exec docker-entrypoint.sh "$@" --datadir="$DADOS" --plugin-load-add=auth_socket.so
