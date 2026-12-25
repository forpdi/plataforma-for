
![PlataformaFor_logo](https://raw.githubusercontent.com/forpdi/plataforma-for/master/frontend-web/img/plataforma-for-logo.svg)

Plataforma Open Source para:

- Criação, gerenciamento, acompanhamento e divulgação de Planos de Desenvolvimento Institucional (PDI).
- Criação, gerenciamento, acompanhamento e divulgação de Planos de Gestão de  Riscos.

Website Plataforma FOR: [https://www.unifal-mg.edu.br/plataformafor/](https://www.unifal-mg.edu.br/plataformafor/)

**Sumário**

- [Instalação com Docker](#instalação-com-docker)
- [Tecnologias](#tecnologias)
- [Instalação sem Docker](#instalação-sem-docker)
- [Atualização de versões anteriores](#atualização-de-versões-anteriores)
- [Licença](#licença)
- [Documentos e Capacitação](#documentos-e-capacitação)

## Instalação com Docker

É preciso ter o Docker com o Compose 2.24 ou mais novo.

```shell
git clone https://github.com/forpdi/plataforma-for.git
cd plataforma-for
cp .env.exemplo .env   # defina DB_PASSWORD e ADMIN_INITIAL_PASSWORD
docker compose up -d --build
```

O sistema fica em http://localhost e só atende a própria máquina. As imagens são construídas a partir da cópia local do código. Se o comando terminar com erro, veja o motivo em `docker compose logs forpdi-backend`.

**Primeiro acesso:**

1. Entre com `admin@forpdi.org` e a senha definida em `ADMIN_INITIAL_PASSWORD`. Se ela não foi definida, o sistema gera uma senha e a escreve uma única vez no log: `docker compose logs forpdi-backend | grep -i senha`.
2. Troque a senha.
3. Em `http://localhost/#/system/companies`, cadastre a instituição.
4. Em `http://localhost/#/system/domains`, cadastre o domínio. O host é o endereço digitado no navegador, com a porta se não for a padrão. O endereço base, com `https://` em produção, entra em todos os links enviados por e-mail. Sem o domínio, só o administrador do sistema consegue entrar.

O [vídeo dos primeiros passos](https://youtu.be/4INjIqucYRo) mostra as configurações iniciais.

**Em produção:**

- Coloque um servidor com HTTPS à frente do contêiner `forpdi-frontend`. O cookie de sessão não funciona sem HTTPS, exceto em `localhost`.
- Esse servidor deve manter o cabeçalho `Host` original, que identifica a instituição, e enviar o IP de quem acessa em `X-Forwarded-For`.
- No `.env`, troque `SYS_BASEURL` pelo endereço público e informe em `TRUSTED_PROXY` o endereço de onde o proxy chega ao contêiner. **Sem isso, todas as pessoas parecem ter o mesmo IP, e os erros de senha de uma podem bloquear o acesso das outras.** Se o proxy roda na própria máquina, o endereço é o que este comando mostra: `docker network inspect plataforma-for_web -f '{{(index .IPAM.Config 0).Gateway}}'`.
- O proxy precisa repassar o tamanho dos envios (`Content-Length`). Os enviados em blocos (`Transfer-Encoding: chunked`) são recusados com o erro 403.
- Dê ao proxy um tempo de resposta de 15 minutos. Importar ou copiar planos grandes demora, e um tempo menor mostra erro em uma operação que termina: quem a repete duplica os planos.
- Por padrão, o sistema só atende a própria máquina. Se o proxy estiver em outra, troque `HTTP_BIND` e libere a porta no firewall só para ele.
- Preencha no `.env` os dados do servidor de e-mail (`SMTP_*`). Sem ele não funcionam os convites, a recuperação de senha nem o primeiro acesso de quem já tem conta em outra instituição.
- Nunca publique as portas do banco nem do WildFly.
- Faça backup dos volumes `banco`, `arquivos` e `imagens`.
- As imagens são fixadas por digest e não se atualizam sozinhas. Acompanhe as correções de segurança e troque os digests nos `Dockerfile` e no `docker-compose.yml`. Os verificadores de dependências não apontam todas: confira também os avisos da Oracle (MySQL e Connector/J), do WildFly e do Apache.

## Tecnologias

- Backend: Java 25, WildFly 42 (Jakarta EE 10), VRaptor 4, Hibernate 5.6 e MySQL 8.4.
- Frontend: React 15, Backbone, Flux e webpack 5.
- Build: Maven 3.9 ou mais novo, com JDK 17 ou mais novo, Node.js 24 e Yarn 1.22.

## Instalação sem Docker

### Build

```shell
# Backend: gera backend-java/target/plataforma-for.war
cd backend-java
mvn --strict-checksums -f libs/pom.xml clean install   # bibliotecas adaptadas ao Jakarta EE
mvn --strict-checksums clean package

# Frontend: gera frontend-web/dist
cd ../frontend-web
yarn install --frozen-lockfile --ignore-scripts
yarn build
```

### Configuração

As configurações são lidas, nesta ordem, da variável de ambiente, da propriedade da JVM e do arquivo de propriedades usado no build (`dev.properties`). **Use variáveis de ambiente para as senhas**, porque o que está no arquivo de propriedades fica gravado no WAR.

| Variável | Uso |
|---|---|
| `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USERNAME`, `DB_PASSWORD` | Conexão com o banco |
| `ADMIN_INITIAL_PASSWORD` | Senha inicial do administrador (mínimo de 8 caracteres) |
| `SYS_BASEURL` | Endereço público do sistema, terminado em `/plataforma-for/` |
| `SYS_INTERNALURL` | Endereço que as tarefas agendadas usam para chamar o próprio WildFly, como `http://localhost:8080/plataforma-for/` |
| `SMTP_HOST`, `SMTP_PORT`, `SMTP_USER`, `SMTP_PASSWORD`, `SMTP_TLS`, `SMTP_SSL`, `SMTP_FROM_NAME`, `SMTP_FROM_EMAIL` | Envio de e-mails |
| `STORE_FILES`, `STORE_PDFS` | Pastas dos anexos e dos PDFs temporários. O usuário do WildFly precisa poder gravar nelas, e o Apache não deve servi-las |
| `SESSION_COOKIE_SECURE` | `false` permite o acesso sem HTTPS. Use só em testes |

As imagens enviadas ficam em `/var/www/html/forpdi/upload` (`web.xml`), que o Apache publica em `/upload`.

### Banco de dados

```sql
CREATE DATABASE forpdi_db CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci;
CREATE USER 'forpdi'@'localhost' IDENTIFIED BY 'uma-senha-forte';
GRANT ALL ON forpdi_db.* TO 'forpdi'@'localhost';
```

O sistema cria as tabelas na primeira execução.

### Pastas de arquivos

Crie as pastas com o usuário que executa o WildFly como dono (aqui, `wildfly`) e aponte `STORE_FILES` e `STORE_PDFS` para as duas últimas:

```shell
install -d -o wildfly /var/www/html/forpdi/upload /var/forpdi/files /var/forpdi/pdfs
```

### WildFly

Baixe o [WildFly 42.0.1.Final](https://www.wildfly.org/downloads/) e confira o hash publicado. Depois:

```shell
/opt/wildfly/bin/jboss-cli.sh --file=backend-java/conf/wildfly.cli
cp backend-java/target/plataforma-for.war /opt/wildfly/standalone/deployments/
/opt/wildfly/bin/standalone.sh   # atende apenas em 127.0.0.1
```

O `wildfly.cli` faz o WildFly confiar no IP informado pelo Apache. Por isso, **a porta 8080 não pode ficar acessível de fora do servidor**.

### Apache

Instale o Apache 2.4.72 ou mais novo com os módulos `ssl`, `headers`, `proxy` e `proxy_http`. Copie o conteúdo de `frontend-web/dist` para `/var/www/html/forpdi`, sem apagar a pasta `upload`, e `frontend-web/conf/plataforma-for.conf` para a pasta de configuração, trocando nele o caminho do `<Directory>`. Esse arquivo define a política de conteúdo e os demais cabeçalhos de segurança.

```apache
<VirtualHost *:80>
	ServerName for.exemplo.edu.br
	Redirect permanent / https://for.exemplo.edu.br/
</VirtualHost>

<VirtualHost *:443>
	ServerName for.exemplo.edu.br
	DocumentRoot /var/www/html/forpdi

	SSLEngine on
	SSLProtocol -all +TLSv1.2 +TLSv1.3
	SSLCertificateFile /etc/ssl/for/cert.pem
	SSLCertificateKeyFile /etc/ssl/for/chave.pem

	# Os links de convite e de nova senha não podem aparecer no log.
	CustomLog /var/log/for-acesso.log combined "expr=!(%{REQUEST_URI} =~ m#^/plataforma-for/api/user/(register|reset)/.#)"

	# O navegador não pode informar outro IP de origem.
	RequestHeader unset X-Forwarded-For early
	RequestHeader unset X-Forwarded-Host early
	RequestHeader unset X-Forwarded-Port early
	RequestHeader unset Forwarded early
	RequestHeader set X-Forwarded-Proto https

	<Location "/plataforma-for/">
		ProxyPreserveHost On
		ProxyPass http://127.0.0.1:8080/plataforma-for/ timeout=900
	</Location>
</VirtualHost>
```

## Atualização de versões anteriores

Esta versão troca a plataforma inteira e corrige falhas de segurança que atingem todas as anteriores.

### Instalação feita com Docker

O banco antigo ficava em um volume sem nome, que o novo `docker-compose.yml` **não** reaproveita. Se você só atualizar o código, o sistema sobe vazio. Copie os dados antes, com a versão antiga no ar. As cópias têm dados pessoais, então ficam fora da pasta do código:

```shell
docker compose exec -T forpdi-database sh -c \
  'exec mysqldump -uroot -p"$MYSQL_ROOT_PASSWORD" --single-transaction plataformafor' > ../banco.sql
tail -1 ../banco.sql   # precisa mostrar "-- Dump completed"

# Se alguma destas pastas não existir, não há arquivos dela para copiar.
docker compose exec -T forpdi-backend tar -C /var/www/html/forpdi/upload -cf - . > ../imagens.tar
docker compose exec -T forpdi-backend tar -C /var/forpdi/files -cf - . > ../arquivos.tar

docker compose stop
```

Atualize o código, crie o `.env` como em [Instalação com Docker](#instalação-com-docker), com os dados do servidor de e-mail (`SMTP_*`), e restaure:

```shell
# As tabelas antigas eram latin1, que não aceita símbolos como ≥ e →.
sed '/^) ENGINE=/s/CHARSET=latin1/CHARSET=utf8mb3/' ../banco.sql > ../banco-utf8.sql

docker compose up -d --wait forpdi-database
docker compose exec -T forpdi-database sh -c \
  'exec mysql -u"$MYSQL_USER" -p"$MYSQL_PASSWORD" "$MYSQL_DATABASE"' < ../banco-utf8.sql

docker compose build
# Restaure os arquivos antes de iniciar o sistema, que tira os anexos antigos da pasta pública.
# Um arquivo vazio indica que a pasta não existia.
[ ! -s ../imagens.tar ] || docker compose run --rm -T --no-deps forpdi-backend tar -C /var/www/html/forpdi/upload -xf - < ../imagens.tar
[ ! -s ../arquivos.tar ] || docker compose run --rm -T --no-deps forpdi-backend tar -C /var/forpdi/files -xf - < ../arquivos.tar

# Tira os anexos antigos da pasta pública. Se demorar mais de 10 minutos ou o sistema não iniciar, o
# comando termina com erro: veja o motivo em "docker compose logs forpdi-backend" e rode de novo.
docker compose up -d --wait forpdi-backend

docker compose logs forpdi-backend | grep -iE "anexo|arquivo|agregado|estrutura|vínculo"
```

Confira o log **antes de liberar o acesso**. A última linha precisa ser "Nenhum anexo antigo continua na pasta pública". Se não for, as imagens que restaram lá abririam sem login: corrija a causa, rode `docker compose restart forpdi-backend` e confira de novo.

```shell
docker compose up -d
```

Não use `docker compose down -v` nem `docker volume prune` antes de conferir os dados: eles apagam o banco antigo.

### Instalação sem Docker

1. Faça backup do banco e das pastas de arquivos (`/var/www/html/forpdi/upload` e a de `store.files`).
2. Instale o MySQL 8.4.13.1 ou uma correção mais nova dele e restaure nele um `mysqldump` do banco antigo. Se as tabelas forem `latin1`, converta o arquivo com o `sed` mostrado acima. Não reaproveite a pasta de dados do 5.7.
3. Instale o WildFly 42.0.1 com o Java 25.0.5 ou uma correção mais nova dele. **Não copie o `standalone.xml` nem o `standalone.conf` antigos.**
4. Crie as [pastas de arquivos](#pastas-de-arquivos) e copie para elas os arquivos do backup, com o mesmo dono, antes de iniciar o WildFly.
5. Inicie o WildFly com o Apache parado e espere `curl -sf http://localhost:8080/plataforma-for/environment` funcionar. Confira no log a linha "Nenhum anexo antigo continua na pasta pública". Se ela não aparecer, as imagens que restaram lá abririam sem login: corrija a causa e reinicie o WildFly antes de seguir.
6. Troque o proxy AJP (`/forpdi`) do Apache pela configuração acima, inicie-o e feche as portas 8009, 8080, 9990 e 3306 para a rede.
7. Troque as senhas do banco e do SMTP, porque as antigas estavam no repositório público. A `crypt.key` deixou de ser usada.

### O que muda

Na primeira inicialização:

- Os convites ainda não aceitos deixam de valer. Reenvie-os na tela de usuários.
- Todos precisam entrar de novo. As senhas continuam valendo e são regravadas com um algoritmo mais forte no próximo acesso.
- A senha padrão `12345` do administrador é trocada pela de `ADMIN_INITIAL_PASSWORD` ou por uma aleatória, escrita no log. As contas `gustavo@`, `everton@` e `guilherme@forpdi.org` perdem o acesso se ainda usarem essa senha.
- A senha de quem participa de uma só instituição passa a valer apenas nela. Se a pessoa for vinculada a outra, precisa criar uma nova senha em "Esqueceu sua senha?" para entrar nela, porque não há como saber se foi um administrador que definiu a atual.
- Quem for vinculado a mais uma instituição só entra nela depois de abrir um link enviado ao próprio e-mail, como o de "Esqueceu sua senha?". Sem isso, uma pessoa poderia pôr na própria conta o e-mail de outra e receber o acesso dela.
- Os anexos antigos saem da pasta pública, onde abriam sem login e com nomes previsíveis. Enquanto eles são movidos, o sistema responde com o erro 503. O log mostra quantos foram movidos e quais falharam. O que for interrompido ou falhar é refeito na próxima inicialização. Se os arquivos forem copiados depois, reinicie o sistema.
- Com o painel da comunidade desabilitado, o servidor também deixa de responder a quem não entrou. Antes, só a tela sumia.
- Os anexos com acento no nome são encontrados mesmo que o servidor antigo não usasse UTF-8, como na imagem Docker antiga, que gravava `?` no lugar de cada acento. Se o log disser que um arquivo **pode ser** um anexo, confira o conteúdo, renomeie-o com o nome do anexo ou retire-o da pasta, e reinicie. Se disser que há mais de um arquivo com o mesmo nome, um deles foi entregue ao anexo e o outro foi para a pasta privada, sem abrir pelo sistema: compare o conteúdo dos dois. Se disser que não dá para saber qual é a foto ou o logotipo, nada foi movido e **os dois arquivos continuam públicos**: troque a imagem no sistema, retire da pasta só a antiga e reinicie.
- Se uma instituição usava a estrutura de outra nos planos de metas, ela recebe a própria cópia. Isso é comum quando há mais de uma instituição, porque a tela antiga escolhia a estrutura de número 1 se só houvesse uma na lista. O log diz quais foram copiadas. Se a estrutura tiver cronogramas ou tabelas com linhas, elas eram compartilhadas e ficam nas duas: confira e exclua as que não forem da instituição.
- Processos, estruturas e anexos sem instituição são associados à que os utiliza. **Um anexo que ninguém utiliza deixa de abrir** até que o `company_id` dele seja preenchido na tabela `fpdi_archive`.
- Na versão antiga, quem enviava um anexo no ForRisco com o nome de um já existente recebia o existente, mesmo que fosse de outra instituição, e o próprio arquivo não era gravado. Cada instituição continua abrindo o que já abria, e o log diz quais são esses anexos: **confira o conteúdo em cada uma** e envie o arquivo certo se for preciso.
- Os anexos de um plano importado de outra instituição só abrem na original. O log diz quais são.
- O log também aponta os vínculos entre registros de instituições diferentes, que só a API permitia criar e que agora impedem abrir algumas telas.

Confira também:

- Revise os administradores do sistema e as permissões concedidas. Versões anteriores permitiam que qualquer usuário se promovesse.
- O limite de um arquivo de importação de planos é 10 MB. Para aumentá-lo, mude `Content-Length` em `frontend-web/conf/plataforma-for.conf`, `max-post-size` no WildFly e, no código, `fbkupload` e `importPlans`.
- Logotipos hospedados em outros sites não aparecem mais nos PDFs. Envie o arquivo pelo sistema.
- As imagens (fotos, logotipos e as dos textos) ficam na pasta `/upload` e abrem para quem souber o endereço.
- Um anexo excluído deixa de abrir, mas o arquivo continua na pasta `store.files`, para o caso de uma exclusão por engano. Para apagá-lo de vez, localize o `storedName` dele na tabela `fpdi_archive`. Se a atualização foi interrompida, pode haver outras cópias: são os arquivos terminados em `.antigo` cujo nome não aparece nessa coluna.
- A exportação de planos não leva os arquivos anexados nem, nos indicadores agregados, os componentes que são de outro PDI. Os anexos de outra instituição ou exportados por uma versão anterior são ignorados na importação, com um aviso no log. Os elementos orçamentários com o nome de um já existente na instituição são reaproveitados, e o saldo deles passa a contar os orçamentos importados: pode ficar negativo se o valor não bastar. As pessoas indicadas como responsáveis são reconhecidas pelo e-mail e ficam em branco se não participarem da instituição, com um aviso no log. Em um arquivo exportado por uma versão anterior, isso também ocorre em tabelas, cronogramas e documentos, se a pessoa não for responsável por um nível do plano, e nos níveis, se o campo não se chamar "Responsável" ou se houver mais de uma pessoa no mesmo nível.
- Editar um plano de risco em versões anteriores podia trocar a política dele, sem aviso, e editar uma meta podia trocar o responsável que tinha saído da instituição. Confira a política de cada plano e os responsáveis pelas metas.
- Os nomes de graus, probabilidades e impactos das políticas não podem mais ter `]` nem `;`, que impediam de ler a matriz de volta. O sistema pede outro nome na próxima edição da política.
- O saldo dos elementos orçamentários é refeito na inicialização com os orçamentos em uso. As versões anteriores não contavam os das cópias de planos nem devolviam os dos PDIs excluídos, e por isso ele pode mudar e até ficar negativo.
- Se o MySQL não for o do `docker-compose.yml`, o `binlog_format` precisa ser `ROW`, que é o padrão, ou `MIXED`.
- Só em estruturas próprias com campos do tipo porcentagem: as versões anteriores gravavam `5%` de duas formas, que nem sempre se distinguem. As que puderam ser reconhecidas são convertidas na inicialização, e o log informa quantas foram. Confira os valores.
- Estas telas das versões anteriores mudavam dados sem avisar, e o sistema não tem como desfazer. Confira:
  - na tabela de metas, confirmar um alcançado de 1.000 ou mais, mesmo sem mudá-lo, gravava o valor dividido por 1.000;
  - editar um risco com mais de uma atividade ligava todas ao processo da última;
  - editar um plano de ação concluído o reabria;
  - nas tabelas, passar a editar outra linha sem fechar a primeira podia gravar na segunda os valores da primeira;
  - no plano de metas, as datas escolhidas eram descartadas, com aviso de sucesso.
- Gravar uma seção do documento do PDI com um campo vazio podia passar o texto de cada campo seguinte para o anterior. O sistema não tem como desfazer a troca: confira os textos das seções.
- Nos PDIs copiados por versões anteriores, os indicadores agregados continuam compostos pelos do original, e os dois mudam juntos. O log da inicialização diz quais conferir: refaça a composição com os indicadores da própria cópia. Eles também impedem a exclusão dos indicadores do original.
- Nos documentos de PDIs copiados ou importados por versões anteriores, o campo de plano de metas continua apontando para o plano do original. A tela mostra que o valor não está na lista, e o PDF sai sem as tabelas desse plano. Escolha o plano de novo em cada campo.
- Datas de metas, indicadores e documentos salvas no fim do mês podiam ser gravadas com outro dia. Confira as que caem nos primeiros dias de um mês.

## Licença

O ForPDI/ForRisco é disponibilizado sob a licença Apache License 2.0.

## Documentos e Capacitação

- [Capacitação Online](https://www.youtube.com/channel/UC1DP0ZGoTm0OlX-vOc-Ns5Q/videos)
- [Diagrama Entidade-Relacionamento ForPDI](https://github.com/forpdi/plataforma-for/blob/master/doc/diagram_forpdi.pdf)
- [Diagrama Entidade-Relacionamento ForRisco](https://github.com/forpdi/plataforma-for/blob/master/doc/diagram_forrisco.pdf)
- [Diagrama Entidade-Relacionamento ForPDI + ForRisco](https://github.com/forpdi/plataforma-for/blob/master/doc/diagram.pdf)
- [Dicionário de Dados ForPDI](https://github.com/forpdi/plataforma-for/blob/master/doc/dictionary_forpdi.html)
- [Dicionário de Dados ForRisco](https://github.com/forpdi/plataforma-for/blob/master/doc/dictionary_forrisco.html)
- [Dicionário de Dados ForPDI + ForRisco](https://github.com/forpdi/plataforma-for/blob/master/doc/dictionary.html)
- [Documentação do Sistema (ForPDI)](https://github.com/forpdi/plataforma-for/blob/master/doc/FORPDI_documentacao%20do%20sistema.pdf)
- [Documentação da Interface (ForPDI)](https://github.com/forpdi/plataforma-for/blob/master/doc/FORPDI_documentacao%20da%20interface.pdf)
- [Manual ForPDI](https://github.com/forpdi/plataforma-for/blob/master/doc/manual.pdf)
