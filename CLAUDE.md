# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Visão geral

Plataforma FOR: um único sistema com dois módulos que compartilham login, usuários e instituições. **ForPDI** cuida dos planos de desenvolvimento institucional e **ForRisco** da gestão de riscos. São dois projetos independentes, sem build na raiz:

- `backend-java/`: API REST em Java 8, com VRaptor 4, Hibernate e MySQL 5.7. Gera um WAR para WildFly 9.
- `frontend-web/`: SPA em React 15, Backbone e Flux, com webpack 4. Os dois módulos saem no mesmo bundle.

O frontend **não** é empacotado no WAR. Em desenvolvimento, o webpack-dev-server faz proxy de `/plataforma-for/**` para o WildFly.

`doc/` tem os diagramas ER e os dicionários de dados.

## Idioma e commits

**Tudo neste repositório é escrito em português do Brasil (pt-BR)**: documentação, comentários, javadoc, mensagens ao usuário, logs, descrições de testes, mensagens de commit, PRs e issues. Os identificadores do código seguem o padrão existente, quase todo em inglês.

Commits seguem o Conventional Commits, com tipo em inglês e descrição curta em pt-BR: `fix(auth): valida a expiração do token de acesso`. Faça um commit por correção.

## Comandos

O toolchain é antigo (JDK 8, Node 10, WildFly 9) e roda em containers sobre a cópia de trabalho. Execute tudo a partir da raiz do repositório.

### Build

```bash
# Backend: gera backend-java/target/plataforma-for.war
mkdir -p "$HOME/.m2"
docker run --rm -u "$(id -u):$(id -g)" -v "$HOME/.m2:/var/maven/.m2" -e MAVEN_CONFIG=/var/maven/.m2 \
  -v "$PWD/backend-java:/app" -w /app maven:3.6.0-jdk-8 \
  mvn -B -Duser.home=/var/maven clean package

# Frontend: instala as dependências (use yarn; o package-lock.json é ignorado pelo git)
docker run --rm -u "$(id -u):$(id -g)" -e HOME=/tmp -v "$PWD/frontend-web:/app" -w /app \
  node:10.24.1-stretch yarn --frozen-lockfile

# Frontend: build de produção em frontend-web/dist (dispensável para desenvolver)
docker run --rm -u "$(id -u):$(id -g)" -e HOME=/tmp -v "$PWD/frontend-web:/app" -w /app \
  node:10.24.1-stretch yarn build
```

### Subir o ambiente

Os containers compartilham a rede do `forpdi-db`. Assim o `db.host=localhost` do `dev.properties` e o proxy do webpack funcionam sem alteração.

```bash
docker run -d --name forpdi-db \
  -p 127.0.0.1:3306:3306 -p 127.0.0.1:8080:8080 -p 127.0.0.1:8081:8081 \
  -e MYSQL_RANDOM_ROOT_PASSWORD=yes -e MYSQL_DATABASE=forpdi_db -e MYSQL_USER=forpdi \
  -e MYSQL_PASSWORD="$(sed -n 's/^db.password=//p' backend-java/dev.properties)" \
  mysql:5.7.44 --character-set-server=utf8 --collation-server=utf8_general_ci
until docker exec forpdi-db mysqladmin ping -h127.0.0.1 --silent; do sleep 2; done

docker create --name forpdi-app --network container:forpdi-db jboss/wildfly:9.0.2.Final
docker cp backend-java/conf/standalone.conf forpdi-app:/opt/jboss/wildfly/bin/
docker cp backend-java/conf/standalone.xml forpdi-app:/opt/jboss/wildfly/standalone/configuration/
docker cp backend-java/target/plataforma-for.war forpdi-app:/opt/jboss/wildfly/standalone/deployments/
docker start forpdi-app

docker run -d --name forpdi-web --network container:forpdi-db -u "$(id -u):$(id -g)" -e HOME=/tmp \
  -v "$PWD/frontend-web:/app" -w /app node:10.24.1-stretch yarn dev --host 0.0.0.0
```

A aplicação fica em http://localhost:8081. O primeiro deploy leva cerca de um minuto, porque o Hibernate cria o schema. Se reiniciar o `forpdi-db`, reinicie os outros dois depois dele.

- **Mudou o backend:** refaça o build e repita o `docker cp` do WAR. O WildFly faz o redeploy sozinho.
- **Mudou o frontend:** o webpack recompila sozinho.
- **Banco novo:** entre com o administrador inicial (credenciais no `README.md`). Cadastre uma instituição em `#/system/companies` e um domínio com host `localhost:8081` em `#/system/domains`. Sem isso não há tenant, e só o administrador de sistema consegue entrar.
- **Upload de arquivos:** `/var/www/html/forpdi/upload` (`web.xml`) e `/var/forpdi/files` (`store.files`) não existem na imagem do WildFly. Crie-os no container, com dono `jboss`, se precisar testar uploads.

### Testes e lint

Não há testes utilizáveis nem linter. `yarn test` é um stub que falha. No backend, o Surefire está com `<skip>true</skip>` fixo no `pom.xml`, o que `-Dtest` e `-DskipTests=false` não revertem. O único teste, `StructureImporterTest`, lê um caminho absoluto de um arquivo que não está no repositório. `BUILD SUCCESS` só prova que compilou: valide as mudanças com a aplicação no ar.

### Configuração

- O Maven injeta o `dev.properties` nos `.xml` e `.properties` de `src/main/resources` **durante o build**. Mudar os dados do banco exige novo build.
- O que é lido por `SystemConfigs` (chaves de `properties/system.properties`: SMTP, `crypt.key`, `store.*`) aceita variável de ambiente ou propriedade da JVM em tempo de execução. A conexão com o banco não aceita.
- Os perfis `-P prd`, `-P test` e `-P mirror` usam `prd.properties`, `test.properties` e `mirror.properties`, que não são versionados. Crie-os a partir do `dev.properties`.

## Backend

Os pacotes são por funcionalidade, em `org.forpdi.*` (core, planning, dashboard, system) e `org.forrisco.*` (core, risk). Cada uma tem a entidade `X`, a regra de negócio `XBS` e o `XController`. Não há camada DAO: os `XBS` montam `Criteria` do Hibernate direto no `dao` genérico. O ForRisco depende do core do ForPDI.

As classes base vêm da biblioteca externa `vraptor-boilerplate` (pacote `br.com.caelum.vraptor.boilerplate`), cujo código não está aqui: `HibernateBusiness`, `SimpleLogicalDeletableEntity`, `PaginatedList` e o `AbstractController` que o `org.forpdi.core.abstractions.AbstractController` estende.

### Requisições

- As rotas são anotações nos métodos (`@Get(BASEPATH + "/plan")`) e ficam sob `/plataforma-for/api`.
- As chaves do JSON enviado precisam ter **o mesmo nome dos parâmetros do método**: `{"policy": {...}}` para `savePolicy(Policy policy)`. Renomear um parâmetro quebra o frontend.
- A resposta é `{success, message, error, data}`, mais `total` em listas. `fail(msg)` responde 400 e erro de validação responde 409.
- `fail()` não interrompe o método: use `return` em seguida. `success("texto")` põe a string em `message`, não em `data`.
- A base da paginação varia por endpoint (alguns começam em 0, outros em 1). Confira o `XBS`.

### Autorização

- Endpoint sem `@Permissioned` é **público**. `@Permissioned` sem argumentos exige apenas login.
- O acesso é liberado se o nível do usuário for suficiente **ou** se ele tiver qualquer uma das permissões listadas. A recusa responde 401, não 403.
- Nível e permissões ficam em cache na sessão. Uma mudança só vale após novo login.
- Uma permissão nova precisa ser registrada em `PermissionFactory` e espelhada em `frontend-web/jsx/planning/enum/PermissionsTypes.json`.
- Permissões e tipos de atributo são gravados no banco pelo **nome canônico da classe**. Mover ou renomear essas classes quebra dados existentes.

### Multi-tenancy

O tenant é a `Company`, resolvida pela correspondência exata entre o header `Host` (com a porta) e `CompanyDomain.host`. Injete com `@Inject @Current CompanyDomain domain`, que é `null` quando nenhum domínio corresponde.

**O isolamento é manual**, sem filtro global. Em listagens, filtre por `company` com `Restrictions` ou `CriteriaCompanyFilter`. `exists(id, X.class)` busca só pelo ID, então confira a que instituição o registro pertence. Só as entidades raiz têm `company` (`PlanMacro`, `Structure`, `Policy`, `Process`...); as demais chegam a ela por join.

### Persistência

- Toda entidade nova precisa de um `<mapping>` em `hibernate.cfg.xml`.
- O schema evolui por `hbm2ddl.auto=update`, sem migrations. Renomear ou remover colunas exige SQL manual.
- A exclusão é lógica: `setDeleted(true)` e `persist`. Toda consulta precisa filtrar `deleted = false`, e `exists()` também devolve registros excluídos.
- Cada `persist` é uma transação própria. Para operações atômicas, use `dao.execute(session -> ...)`.
- Campos `@Transient` **são** serializados no JSON e servem para devolver dados calculados. Para omitir um campo da resposta, use `@SkipSerialization`.

### Domínio do ForPDI

A hierarquia dos planos é definida por metadados, não por tabelas:

```
Company ─< PlanMacro ─< Plan >─ Structure ─< StructureLevel ─< Attribute
                          └──< StructureLevelInstance (árvore) ─< AttributeInstance
```

- `PlanMacro` é o PDI e `Plan` é um plano de metas. A `Structure` é importada de XML (exemplo: `structure_forplad_2.0.xml`).
- **Metas, indicadores e objetivos não têm entidade própria.** São `StructureLevelInstance` cujo `StructureLevel` tem a flag `goal`, `indicator` ou `objective`. O campo `parent` é um `Long` solto, não uma associação.
- Os valores ficam em `AttributeInstance`. O código acha os atributos especiais (esperado, alcançado, polaridade) por flags em `Attribute`, não pelo nome.
- O desempenho é assíncrono: `OnLevelInstanceUpdateTask` roda a cada 60 s e propaga o cálculo da meta até o `Plan`. A fila fica em memória e se perde ao reiniciar; `POST /api/planmacro/{id}/schedule-recalculation` refaz o cálculo.
- Criar um `PlanMacro` também cria o documento padrão, cujo conteúdo está fixo em `ForpladHelper`.

### Domínio do ForRisco

```
Company ─< Policy ─< PlanRisk ─< Unit (subunidades via parent) ─< Risk ─< Monitor, Incident, Contingency
```

A `Policy` guarda a matriz de risco como strings delimitadas. O nível do risco vem de probabilidade × impacto nessa matriz, e salvar um `Monitor` atualiza o risco. `RiskStrategy` liga um risco a um objetivo do ForPDI.

### Backup e PDF

- `BackupAndRestoreHelper` exporta e importa **somente dados do ForPDI**, entidade por entidade. Uma entidade nova ligada a `PlanMacro` precisa ser incluída à mão na exportação e na importação.
- `PDFgenerate` gera os PDFs dos dois módulos.

## Frontend

- `jsx/core` é compartilhado, `jsx/planning` e `jsx/dashboard` são do ForPDI e `jsx_forrisco/` é do ForRisco, que reutiliza bastante código de `jsx/`.
- Não há imports relativos. O alias `forpdi/` aponta para `frontend-web/` (`forpdi/jsx/core/...`).
- Os componentes usam `React.createClass` com `contextTypes`. `Application.jsx` fornece `toastr`, `roles`, `permissions` e `accessLevel` pelo contexto.
- Todas as rotas estão em `jsx/AppSetup.jsx`, com `hashHistory`. As do ForRisco ficam sob `forrisco`.
- O `index.html` carrega `/plataforma-for/environment`, que define o global `EnvInfo` (instituição, tema, mensagens). **Sem o backend no ar, o frontend não inicia.**

### Stores

As stores estendem `Fluxbone.Store` (`jsx/core/store/Fluxbone.jsx`), uma Collection do Backbone ligada a um dispatcher único. O ciclo é `Store.on(evento, callback, this)`, depois `Store.dispatch({action, data, opts})`, e a store responde com `trigger(evento, resposta)`.

- A action `'unit-newUnit'` chama o método `newUnit`. O trecho após o hífen precisa ser o nome exato do método.
- Defina `dispatchAcceptRegex` em cada store. O padrão aceita as actions de todas as outras.
- Passe `this` como terceiro argumento de `on`. Sem ele, o `off(null, null, this)` do `componentWillUnmount` não remove o listener.
- Os nomes de eventos não seguem padrão e alguns têm erros de grafia. Copie-os da store.
- Muitas stores disparam o evento de sucesso também em caso de erro, com `{msg, data: {id: null}}` ou o jqXHR. Teste `data.id`, não só `data`.
- Um 401 só dispara `"unauthorized"`, que ninguém escuta: falta de permissão falha em silêncio na tela.

### Mensagens e estilos

- Os textos da interface ficam **no backend**, em `src/main/resources/properties/messages.properties` (acentos como `\uXXXX`), e podem ser sobrescritos por instituição. Use `Messages.get(chave)` para string e `Messages.getEditable(...)` para elemento editável.
- Um partial SCSS novo precisa ser importado em `sass/theme-default.scss`. Não edite `sass/bootstrap/`; use `sass/dependencies/_bootstrap-variables.scss`.

## Problemas conhecidos

O contexto da aplicação mudou de `/forpdi` para `/plataforma-for` (commits `2931d1c3` e `923cd178`), mas parte do repositório não acompanhou:

- `frontend-web/conf/apache-forpdi.conf` e os exemplos de Apache do `README.md` ainda fazem proxy de `/forpdi`. Por isso, o frontend do `docker-compose.yml` não alcança a API.
- O `README.md` cita `forpdi.war`; o arquivo gerado é `plataforma-for.war`.
- O link de recuperação de senha é montado substituindo `forpdi/api/user/recover` na URL (`UserController`), trecho que não existe mais no caminho atual.

Além disso, os Dockerfiles do `docker-compose.yml` clonam o `master` do GitHub: **alterações locais não entram nessas imagens.**
