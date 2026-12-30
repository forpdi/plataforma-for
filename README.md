
![PlataformaFor_logo](https://raw.githubusercontent.com/forpdi/plataforma-for/master/frontend-web/img/plataforma-for-logo.svg)

[![Testes](https://github.com/forpdi/plataforma-for/actions/workflows/testes.yml/badge.svg?branch=master)](https://github.com/forpdi/plataforma-for/actions/workflows/testes.yml?query=branch%3Amaster)
[![Última versão](https://img.shields.io/github/v/release/forpdi/plataforma-for?label=vers%C3%A3o)](https://github.com/forpdi/plataforma-for/releases/latest)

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

É preciso ter o Docker com o Compose 2 ou mais novo.

```shell
git clone https://github.com/forpdi/plataforma-for.git
cd plataforma-for
docker compose up -d --build
```

O sistema fica em http://localhost, na porta 80 de todos os endereços da máquina. Nenhuma configuração é obrigatória: a senha do banco é gerada sozinha. Para mudar algum valor, copie o `.env.exemplo` para `.env`. As imagens são construídas a partir da cópia local do código. Se o comando terminar com erro, veja o motivo em `docker compose logs forpdi-database forpdi-backend`.

**Primeiro acesso:**

1. Entre com `admin@forpdi.org` e a senha definida em `ADMIN_INITIAL_PASSWORD`. Se ela não foi definida, o sistema gera uma senha e a escreve uma única vez no log: `docker compose logs forpdi-backend | grep -i senha`.
2. Troque a senha.
3. Em `http://localhost/#/system/companies`, cadastre a instituição.
4. Em `http://localhost/#/system/domains`, cadastre o domínio. O host é o endereço digitado no navegador, com a porta se não for a padrão. O endereço base, com `https://` em produção, entra em todos os links enviados por e-mail. Sem o domínio, só o administrador do sistema consegue entrar.

O [vídeo dos primeiros passos](https://youtu.be/4INjIqucYRo) mostra as configurações iniciais.

**Em produção:**

- Coloque um servidor com HTTPS à frente do contêiner `forpdi-frontend`. Sem HTTPS, as senhas e os cookies trafegam às claras.
- Esse servidor deve manter o cabeçalho `Host` original, que identifica a instituição, e enviar o IP de quem acessa em `X-Forwarded-For`.
- No `.env`, troque `SYS_BASEURL` pelo endereço público, usado nos links dos e-mails das instituições sem domínio cadastrado.
- Se as pessoas acessam sem passar por um proxy, defina `TRUSTED_PROXY=127.0.0.1`. O padrão aceita o IP informado por qualquer endereço de rede interna, e o Docker entrega como internas também as conexões por IPv6. Quem chega assim poderia informar outro IP, para escapar do limite de tentativas de login ou gastar o de outra pessoa. Com `127.0.0.1`, todos os que chegam por IPv6 parecem ter o mesmo IP: se forem muitos, prefira um proxy.
- Com um proxy, faça-o trocar o `X-Forwarded-For` que recebe, em vez de acrescentar a ele. Senão, quem passa por ele a partir da rede interna também poderia informar outro IP. Se o proxy fica em outra máquina e chega por IPv4, definir `TRUSTED_PROXY` só com o IP dele tem o mesmo efeito.
- O IP informado em `X-Forwarded-For` só vale se o proxy chegar de um endereço de rede interna, como `10.x` ou `192.168.x`. Se ele chegar de outro, informe-o em `TRUSTED_PROXY`. **Sem isso, todas as pessoas parecem ter o mesmo IP, e os erros de senha de uma podem bloquear o acesso das outras.**
- O proxy precisa repassar o tamanho dos envios (`Content-Length`). Os enviados em blocos (`Transfer-Encoding: chunked`) são recusados com o erro 403.
- Dê ao proxy um tempo de resposta de 15 minutos. Importar ou copiar planos grandes demora, e um tempo menor mostra erro em uma operação que termina: quem a repete duplica os planos.
- Não deixe a porta 80 do sistema acessível sem passar pelo proxy. Se ele estiver na mesma máquina, defina `HTTP_BIND=127.0.0.1:8088`, ou outra porta livre que não seja a 8009 nem a 8080, que o sistema já usa; se estiver em outra, só ele deve alcançar a porta. Para isso, defina `HTTP_BIND` com o IPv4 deste servidor, como `192.168.0.10:80`, o que também deixa de atender por IPv6, e restrinja o acesso no firewall da rede ou com regras na cadeia `DOCKER-USER`. O `ufw` e outros firewalls instalados na própria máquina [não filtram as portas que o Docker publica assim](https://docs.docker.com/engine/network/packet-filtering-firewalls/).
- Preencha no `.env` os dados do servidor de e-mail (`SMTP_*`). Sem ele não funcionam os convites, a recuperação de senha nem o primeiro acesso de quem já tem conta em outra instituição.
- Não abra para a rede as portas do banco nem do WildFly. As 8009 e 8080 só atendem a própria máquina, para quem usa um Apache instalado nela. Com um Docker anterior ao 28, outras máquinas da mesma rede local ainda conseguem alcançá-las: atualize-o. Se o Apache se conecta por AJP, você pode exigir uma senha dele com `AJP_SECRET`, no `.env`, e `secret=`, no `ProxyPass`.
- Faça backup do banco com `docker compose exec -T forpdi-database sh -c 'mysqldump -h127.0.0.1 -uforpdi -p"$(cat /var/lib/forpdi-segredos/banco)" --single-transaction --no-tablespaces plataformafor' > banco.sql` e dos volumes `arquivos` e `imagens`. Se você deu ao sistema os seus próprios volumes ou pastas, os arquivos ficam neles.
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
| `SMTP_HOST`, `SMTP_PORT`, `SMTP_USER`, `SMTP_PASSWORD`, `SMTP_TLS`, `SMTP_SSL`, `SMTP_FROM_NAME`, `SMTP_FROM_EMAIL` | Envio de e-mails. `SMTP_TLS` e `SMTP_SSL` exigem a conexão cifrada e o certificado do servidor. Se ele estiver na rede interna, o certificado pode ter outro nome. Com `SMTP_TLS`, um servidor interno que nunca ofereceu a conexão cifrada continua recebendo sem ela, com um aviso no log. Um que já a usou com esta versão deixa de receber se parar de oferecê-la: se a mudança for esperada, use `SMTP_TLS=false` |
| `STORE_FILES`, `STORE_PDFS` | Pastas dos anexos e dos PDFs temporários. O usuário do WildFly precisa poder gravar nelas, e o Apache não deve servi-las |
| `SESSION_COOKIE_SECURE` | `true` só aceita o login por HTTPS. Sem ela, os cookies exigem HTTPS apenas de quem acessa por HTTPS |
| `AJP_SECRET` | Só como variável de ambiente. Opcional, para quem liga o Apache por AJP: a senha que ele precisa informar, como em `ProxyPass ajp://localhost:8009/plataforma-for secret=a-senha` (Apache 2.4.42 ou mais novo). Use só letras e números, sem acentos. Sem ela, o AJP aceita quem chegar à porta 8009 |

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

Se alguém criou a pasta `/var/www/html/forpdi/upload` dentro do contêiner, que a instalação padrão não tem, copie-a antes: `docker compose cp forpdi-backend:/var/www/html/forpdi/upload ../upload`. Sem um volume, ela se perde sempre que o contêiner é recriado.

Na pasta em que o sistema foi instalado:

```shell
git pull
docker compose up -d --build
```

Os volumes continuam os mesmos, e o sistema traz sozinho o banco e os arquivos na primeira inicialização. Enquanto isso, ele responde com erro ou não abre: são segundos em um banco pequeno e podem ser minutos em um grande. Se a construção falhar, a versão antiga continua no ar.

- Os dados saem do MySQL 5.7 para o 8.4 em uma cópia, e os anexos também são copiados. É preciso ter livre o triplo do tamanho do banco, mais o tamanho dos anexos e alguns gigabytes para as imagens novas do Docker. Se faltar espaço para os dados, o contêiner não inicia e o log diz o motivo: libere-o e rode `docker compose stop` e `docker compose up -d`. Sem o `stop`, o `up` falha enquanto o contêiner do banco estiver reiniciando.
- O volume antigo continua servindo para voltar atrás, mas sem o que foi gravado depois. Rode `git checkout c0aba6ef`, `docker compose build --build-arg FOR_BRANCH=c0aba6ef` e `docker compose up -d`, sem `down`. Sem o `FOR_BRANCH`, os arquivos antigos do Docker baixariam o código novo. Se você guardou mudanças com `git stash`, rode `git stash pop` depois do primeiro comando. Para atualizar de novo, rode `git checkout master` antes do `git pull` e, se tiver mudado arquivos, `git stash` antes dos dois. Se a pasta de uploads estiver em um volume seu, copie-a antes de atualizar, porque os anexos saem dela e as imagens antigas mudam de nome. Se você já rodou `down`, a versão antiga sobe vazia: indique o volume a ela com o `docker-compose.override.yml` mostrado abaixo.
- Se a versão antiga gravar algo depois disso, a próxima atualização para antes de iniciar e mostra, em `docker compose logs forpdi-database`, os comandos para escolher qual dos dois bancos vale. O outro fica guardado. Se escolher o antigo e se arrepender, o que ele substituiu está em `/var/lib/forpdi-banco`, em uma pasta `dados-ate-` com a data. Se o volume ou a pasta do banco for seu, troque nos comandos `/var/lib/forpdi-banco` por `/var/lib/mysql/plataforma-for`. Veja o nome dela:

  ```shell
  docker compose stop
  docker compose run --rm forpdi-database sh -c 'ls -d /var/lib/forpdi-banco/dados*'
  ```

  E devolva-a, trocando `DATA`. Se o nome estiver errado, nada muda e o sistema continua parado, sem nenhuma mensagem: corrija-o e repita, ou desista com `docker compose up -d`.

  ```shell
  docker compose run --rm forpdi-database sh -c 'cd /var/lib/forpdi-banco && test -d dados-ate-DATA && mv dados dados-trocados-$(date +%s) && mv dados-ate-DATA dados' && docker compose up -d
  ```

- Se o banco ou os arquivos estiverem em um volume com nome ou em uma pasta sua, eles continuam lá, na subpasta `plataforma-for` no caso do banco.
- Não use `docker compose down` antes de a atualização terminar. Na versão antiga, ele já separava o sistema dos próprios dados, que ficavam em volumes sem nome. Se isso aconteceu e o sistema subiu vazio, os dados continuam em um volume solto. Este comando mostra quais têm um banco da plataforma, com a data da última gravação, no horário UTC:

  ```shell
  for v in $(docker volume ls -qf dangling=true); do
    docker run --rm -v "$v:/v:ro" --entrypoint sh platfor-database -c "test ! -d /v/plataformafor || echo $v \$(date -r /v/ibdata1 '+%d/%m/%Y %H:%M')"
  done
  ```

  Indique o seu em um `docker-compose.override.yml`, como abaixo, e rode `docker compose stop`, `docker compose run --rm forpdi-database usar-banco-antigo` e `docker compose up -d`:

  ```yaml
  services:
    forpdi-database:
      volumes: ["antigo:/var/lib/mysql"]
  volumes:
    antigo:
      external: true
      name: o-nome-do-volume
  ```

- Se você editou arquivos do repositório, como o `docker-compose.yml`, um `Dockerfile` ou a configuração do Apache, o `git pull` recusa a atualização e a versão antiga continua no ar. Guarde as suas mudanças com `git stash`, atualize e leve-as para o `.env` (o e-mail, por exemplo: `smtp.host` agora é `SMTP_HOST`) ou para um `docker-compose.override.yml`.
- O `docker-compose.yml` antigo também funciona com as imagens novas, mas use-o só provisoriamente. Com ele, o banco continua no MySQL 5.7, que não recebe mais correções e não aceita símbolos como `≥`, com a senha que está no repositório público e as portas abertas para a rede, e as imagens enviadas não aparecem nas telas. Elas ficam em um volume sem nome: antes de passar para o `docker-compose.yml` novo, copie a pasta de uploads como descrito acima. Com ele também não dá para voltar à versão antiga, que não lê as senhas regravadas.
- Se você copiou a pasta de uploads, guarde a cópia: se voltar à versão antiga, recrie a pasta no contêiner dela e copie os arquivos de novo. Na versão nova, devolva-a com `docker compose cp ../upload/. forpdi-backend:/var/www/html/forpdi/upload` e `docker compose restart forpdi-backend`.
- Um backup feito na versão antiga (o arquivo `.fbk` da tela de exportação) não leva as imagens dos textos. Se as de um backup deste servidor não aparecerem, reinicie o backend. Se o backup veio de outra instalação, mesmo que da mesma instituição, um texto poderia mostrar uma imagem deste servidor, porque os nomes antigos se repetiam. Para evitar isso, atualize a outra instalação, confira no log dela que nenhuma imagem ficou com o nome antigo, exporte de novo e copie a pasta de uploads dela para a daqui: os nomes novos não se repetem. Se não der para atualizá-la, confira os textos importados e insira as imagens de novo.
- As versões anteriores abriam para a rede as portas 8009 e 8080 do WildFly. Agora elas só atendem a própria máquina. Se o seu servidor web fica em outra, publique a porta que ele usa em um `docker-compose.override.yml`, com o IP deste servidor. Só ele deve alcançá-la: restrinja-a no firewall da rede, porque os da própria máquina, como o `ufw`, não filtram as portas que o Docker publica. Se for a 8009, defina também `AJP_SECRET` no `.env` e `secret=` no `ProxyPass`:

  ```yaml
  services:
    forpdi-backend:
      ports: ["192.168.0.10:8009:8009"]
  ```

- O `root` do MySQL só entra de dentro do contêiner, por `docker compose exec` e sem a opção `-h`, e a senha dele deixa de ser conferida, porque a das versões anteriores é pública. Uma rotina como `docker compose exec -T forpdi-database mysqldump -uroot -psenha plataformafor` continua funcionando. Se a sua usa `-h` ou `--protocol=tcp`, retire a opção.
- Não use `docker compose down -v`: ele apaga o banco, os anexos e as imagens do sistema já atualizado, e o sistema sobe vazio. Antes de conferir os dados, também não use `docker volume prune`: depois de um `docker compose down`, ele apaga o banco antigo. E, com um Docker anterior ao 23, nunca o use depois de um `down`: ele apaga também o banco, os anexos e as imagens do sistema atualizado.

Depois, veja se há algo a conferir:

```shell
docker compose logs forpdi-backend | grep -iE "senha|anexo|arquivo|imagem|imagens|agregado|estrutura|vínculo"
```

A linha "Nenhum anexo antigo continua na pasta pública" confirma que os anexos deixaram de abrir sem login. Se ela não aparecer, as linhas anteriores dizem o motivo: corrija e reinicie com `docker compose restart forpdi-backend`.

### Instalação sem Docker

1. Faça backup do banco e das pastas de arquivos (`/var/www/html/forpdi/upload` e a de `store.files`).
2. Instale o MySQL 8.4.13.1 ou uma correção mais nova dele e restaure nele um `mysqldump` do banco antigo. Se as tabelas forem `latin1`, converta o arquivo antes, para que aceitem símbolos como `≥`: `sed '/^) ENGINE=/s/CHARSET=latin1/CHARSET=utf8mb3/' banco.sql > banco-utf8.sql`. Não reaproveite a pasta de dados do 5.7.
3. Instale o WildFly 42.0.1 com o Java 25.0.5 ou uma correção mais nova dele. **Não copie o `standalone.xml` nem o `standalone.conf` antigos.**
4. Crie as [pastas de arquivos](#pastas-de-arquivos) e copie para elas os arquivos do backup, com o mesmo dono, antes de iniciar o WildFly.
5. Inicie o WildFly com o Apache parado e espere `curl -sf http://localhost:8080/plataforma-for/environment` funcionar. Confira no log a linha "Nenhum anexo antigo continua na pasta pública". Se ela não aparecer, as imagens que restaram lá abririam sem login: corrija a causa e reinicie o WildFly antes de seguir.
6. Troque o proxy AJP (`/forpdi`) do Apache pela configuração acima, inicie-o e feche as portas 8009, 8080, 9990 e 3306 para a rede. O AJP continua funcionando, mas as versões anteriores mandavam abri-lo em todos os endereços.
7. Troque as senhas do banco e do SMTP, porque as antigas estavam no repositório público. A `crypt.key` deixou de ser usada.

### O que muda

Na primeira inicialização:

- Os links dos convites ainda não aceitos eram previsíveis e são trocados: quem abrir um deles recebe outro no mesmo e-mail.
- Todos precisam entrar de novo. As senhas continuam valendo e são regravadas com um algoritmo mais forte no próximo acesso.
- A senha padrão `12345` do administrador é pública e passa a servir só para criar outra: entre com ela **logo depois da atualização**, e o sistema pede a nova. Se `ADMIN_INITIAL_PASSWORD` estiver definida, ela já substitui a padrão. As contas `gustavo@`, `everton@` e `guilherme@forpdi.org` perdem o acesso se ainda usarem essa senha.
- A senha de quem participa de uma só instituição passa a valer apenas nela. Se a pessoa for vinculada a outra, precisa criar uma nova senha em "Esqueceu sua senha?" para entrar nela, porque não há como saber se foi um administrador que definiu a atual.
- Quem for vinculado a mais uma instituição só entra nela depois de abrir um link enviado ao próprio e-mail, como o de "Esqueceu sua senha?". Sem isso, uma pessoa poderia pôr na própria conta o e-mail de outra e receber o acesso dela.
- Os anexos antigos saem da pasta pública, onde abriam sem login e com nomes previsíveis. Enquanto eles são movidos, o sistema não abre ou, com um Apache próprio, responde com o erro 503. O log mostra quantos foram movidos e quais falharam. O que for interrompido ou falhar é refeito na próxima inicialização. Se os arquivos forem copiados depois, reinicie o sistema.
- Com o painel da comunidade desabilitado, o servidor também deixa de responder a quem não entrou. Antes, só a tela sumia.
- Os anexos com acento no nome são encontrados mesmo que o servidor antigo não usasse UTF-8, como na imagem Docker antiga, que gravava `?` no lugar de cada acento. Se o log disser que um arquivo **pode ser** um anexo, confira o conteúdo, renomeie-o com o nome do anexo ou retire-o da pasta, e reinicie. Se disser que há mais de um arquivo com o mesmo nome, um deles foi entregue ao anexo e o outro foi para a pasta privada, sem abrir pelo sistema: compare o conteúdo dos dois. Se disser que não dá para saber qual é a foto ou o logotipo, nada foi movido e **os dois arquivos continuam públicos**: troque a imagem no sistema, retire da pasta só a antiga e reinicie.
- Se uma instituição usava a estrutura de outra nos planos de metas, ela recebe a própria cópia. Isso é comum quando há mais de uma instituição, porque a tela antiga escolhia a estrutura de número 1 se só houvesse uma na lista. O log diz quais foram copiadas. Se a estrutura tiver cronogramas ou tabelas com linhas, elas eram compartilhadas e ficam nas duas: confira e exclua as que não forem da instituição.
- Processos, estruturas e anexos sem instituição são associados à que os utiliza. **Um anexo que ninguém utiliza deixa de abrir** até que o `company_id` dele seja preenchido na tabela `fpdi_archive`.
- Cada instituição continua abrindo os anexos que já abria, mesmo os que duas usavam: os de um plano importado de outra e os do ForRisco com o nome de um já existente. Neste último caso, a versão antiga entregava o arquivo existente e não gravava o enviado. O log diz quais são, mas só na inicialização que os move, em geral a primeira: guarde-o, **confira o conteúdo em cada uma** e envie o arquivo certo se for preciso.
- O log também aponta os vínculos entre registros de instituições diferentes, que só a API permitia criar e que agora impedem abrir algumas telas.

Confira também:

- Revise os administradores do sistema e as permissões concedidas. Versões anteriores permitiam que qualquer usuário se promovesse.
- O limite de um arquivo de importação de planos é 10 MB. Para aumentá-lo, mude `Content-Length` em `frontend-web/conf/plataforma-for.conf`, `max-post-size` no WildFly e, no código, `fbkupload` e `importPlans`.
- Nos PDFs, um símbolo que a fonte não tem, como ✓, aparece como um quadrado. Antes, ele sumia.
- Os PDFs só mostram imagens de outros sites se eles forem públicos, usarem as portas 80 ou 443 e responderem em alguns segundos. O limite é de 30 imagens por PDF, com 5 MB cada e 20 MB no total. O logotipo também pode estar na rede da instituição, em qualquer porta.
- Nos níveis do plano, as linhas novas de cronogramas e tabelas só aparecem no nível em que foram criadas. As que já existem continuam em todos os níveis do mesmo tipo.
- As imagens (fotos, logotipos e as dos textos) ficam na pasta `/upload` e abrem para quem souber o endereço. As enviadas a partir desta versão têm um nome aleatório. As fotos de perfil e as imagens dos textos enviadas pelas versões anteriores tinham nomes que davam para adivinhar e ganham um aleatório quando o sistema inicia. A que não puder mudar fica com o nome antigo, e o log avisa. Ela continua a aparecer, a não ser que seja de um texto e tenha uma extensão incomum, como `.jfif`, ou nenhuma.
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
