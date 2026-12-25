# Executado pela imagem do MySQL depois de criar o banco vazio, com o servidor ainda sem rede.
if [ -s $FORPDI_VOLUME/anterior.sql ]; then
	echo "[banco] Gravando os dados da versão anterior..."
	docker_process_sql --database="$MYSQL_DATABASE" < $FORPDI_VOLUME/anterior.sql
	rm -f $FORPDI_VOLUME/anterior.sql
	echo "[banco] Dados da versão anterior gravados."
fi
docker_process_sql < $FORPDI_USUARIO
sync
touch $FORPDI_VOLUME/pronto
