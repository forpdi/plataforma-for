# CLAUDE.md

Este arquivo orienta o Claude Code (claude.ai/code) ao trabalhar com o código deste repositório.

## Visão geral

Plataforma FOR: um único sistema com dois módulos que compartilham login, usuários e instituições. **ForPDI** cuida dos planos de desenvolvimento institucional e **ForRisco** da gestão de riscos. São dois projetos independentes, sem build na raiz:

- `backend-java/`: API REST em Java, com VRaptor 4, Hibernate 5.6 (API `Criteria` legada) e MySQL 8.4. Gera um WAR para WildFly 42 (Jakarta EE 10, Java 25).
- `frontend-web/`: SPA em React 15, Backbone e Flux, com webpack 5. Os dois módulos saem no mesmo bundle.

O frontend **não** é empacotado no WAR. O Apache serve os arquivos estáticos e encaminha `/plataforma-for/**` para o WildFly. Em desenvolvimento, quem faz isso é o webpack-dev-server.

`doc/` tem os diagramas ER e os dicionários de dados.

## Idioma e commits

**Tudo neste repositório é escrito em português do Brasil (pt-BR)**: documentação, comentários, javadoc, mensagens ao usuário, logs, descrições de testes, mensagens de commit, PRs e issues. Os identificadores do código seguem o padrão existente, quase todo em inglês.

Commits seguem o Conventional Commits, com tipo em inglês e descrição curta em pt-BR: `fix(auth): valida a expiração do token de acesso`. Faça um commit por correção.

## Atualizações

**Atualizar precisa ser só trocar a versão, com os mesmos volumes.** Nada pode exigir um passo manual, uma configuração nova ou uma migração feita por quem instalou, nem deixar de abrir dados gravados por versões anteriores. O que os dados antigos precisarem é feito na inicialização (`ApplicationSetup`, `database/entrada.sh` e `backend-java/conf/entrada.sh`). Uma mudança de segurança que altere o que já funcionava precisa manter o uso de quem atualiza.

A versão fica no `backend-java/pom.xml` e no `frontend-web/package.json`. A tag da versão publicada é só o número, como `3.1.0`.

## Comandos

Tudo roda em containers sobre a cópia de trabalho. Execute a partir da raiz do repositório.

### Testes e build

```bash
M2="$HOME/.m2"; mkdir -p "$M2"
# As mesmas imagens dos Dockerfiles, com o digest
MAVEN="$(sed -n 's/^FROM \(maven[^ ]*\).*/\1/p' backend-java/Dockerfile)"
NODE="$(sed -n 's/^FROM \(node[^ ]*\).*/\1/p' frontend-web/Dockerfile)"
mvnfor() { docker run --rm -u "$(id -u):$(id -g)" -v "$M2:/var/maven/.m2" -e MAVEN_CONFIG=/var/maven/.m2 \
  -v "$PWD/backend-java:/app" -w /app "$MAVEN" mvn -B -ntp -C -Duser.home=/var/maven "$@"; }
yarnfor() { docker run --rm -u "$(id -u):$(id -g)" -e HOME=/tmp -v "$PWD/frontend-web:/app" \
  -v "$PWD/docker-compose.yml:/docker-compose.yml:ro" -v "$PWD/README.md:/README.md:ro" \
  -v "$PWD/.env.exemplo:/.env.exemplo:ro" \
  -v "$PWD/backend-java/src:/backend-java/src:ro" -w /app "$NODE" yarn "$@"; }

mvnfor -f libs/pom.xml clean install          # bibliotecas adaptadas: só na primeira vez ou se libs/ mudar
mvnfor clean package                          # testes e WAR em backend-java/target/plataforma-for.war
mvnfor test -Dtest=UserControllerTest         # uma classe
mvnfor test -Dtest='UserControllerTest#emailDeOutraContaEhRecusado'

yarnfor install --frozen-lockfile --ignore-scripts
yarnfor test                                  # node --test em {jsx,jsx_forrisco,conf}/**/*.test.mjs; tela.mjs executa uma tela com React
yarnfor build                                 # frontend-web/dist
```

Não há linter. **Toda correção leva teste.** O GitHub Actions (`.github/workflows/testes.yml`) roda esses testes e o build em cada PR e em cada push no `master`. O repositório só aceita actions fixadas pelo SHA do commit.

### Subir o ambiente

```bash
docker compose up -d --build                  # http://localhost

# Frontend com recarga automática, em http://localhost:8081
docker run -d --name forpdi-web --network plataforma-for_default -p 127.0.0.1:8081:8081 -u "$(id -u):$(id -g)" \
  -e HOME=/tmp -e BACKEND=http://forpdi-backend:8080 -v "$PWD/frontend-web:/app" -w /app \
  "$NODE" yarn dev --host 0.0.0.0             # NODE: definida em "Testes e build"
```

- **Mudou o backend:** `docker compose up -d --build forpdi-backend`.
- **Banco novo:** entre com `admin@forpdi.org`, cadastre uma instituição em `#/system/companies` e um domínio em `#/system/domains` com o host do navegador (`localhost`, ou `localhost:8081` no servidor de desenvolvimento). Sem isso não há tenant, e só o administrador de sistema consegue entrar.
- **A imagem do banco** (`database/`) leva junto o MySQL 5.7, só para ler os dados das versões anteriores em uma cópia do volume antigo. A senha do banco fica no volume `segredos`. Sem ele, o `docker-compose.yml` é o antigo, e valem o usuário e a senha do `docker.dev.properties`.
- **Mudou algo em `database/`:** rode `bash database/teste.sh`, que confere a conversão com um MySQL 5.7 de verdade. Leva alguns minutos.
- **Mudou o `backend-java/conf/entrada.sh`:** rode `bash backend-java/conf/teste-entrada.sh`.

### Testes do backend

- `Cenario` executa os controllers e os `BS` reais contra um H2 em memória, com permissões, sessão e isolamento entre instituições. Cada `executar` equivale a uma requisição.
- `Massa` cria registros válidos de qualquer entidade: `massa.um(Risk.class)`, `massa.com("Unit.user", ana)`.
- `IsolamentoTest` chama **todas** as rotas com registros de outra instituição, todos juntos e um por vez, `RotasTest` exige que toda rota declare quem pode acessá-la e `RespostasTest` confere o código dos controllers. Uma rota nova já entra nesses testes.
- O H2 não prova o CDI, os filtros nem o Apache. Mudanças neles precisam ser conferidas com o ambiente no ar.

### Dependências

- Fixe versões exatas, publicadas há mais de duas semanas. No Docker, fixe também o digest, de uma imagem enviada há mais de duas semanas: o histórico está em `docker-library/repo-info`, no GitHub.
- As correções dos pacotes do sistema que as imagens de base ainda não têm ficam nos `Dockerfile` e em `backend-java/conf/pacotes.txt`, com a versão exata. Retire-as ao trocar a imagem de base por uma que já as tenha.
- `libs/hibernate` tira do Hibernate a estratégia vulnerável à CVE-2026-0603.
- `libs/` recompila VRaptor, vraptor-tasks, vraptor-boilerplate e commons-fileupload a partir dos fontes do Maven Central, trocando `javax` por `jakarta`. Ajustes nessas bibliotecas são feitos nos `pom.xml` de lá, e o código novo fica em `libs/tasks/src`.
- O WAR leva o próprio Hibernate, porque o do WildFly não tem mais a API `Criteria`. Veja `jboss-deployment-structure.xml`.
- Não regenere o `yarn.lock` sem necessidade: há versões seguradas de propósito em `resolutions`.

### Configuração

- `SystemConfigs` lê, nesta ordem: variável de ambiente (`db.password` ou `DB_PASSWORD`), propriedade da JVM e `properties/system.properties`, que o Maven preenche no build com o `dev.properties`.
- **Nenhuma senha vai para o repositório nem para o WAR.** Um teste confere os arquivos `.properties`. A exceção é o `docker.dev.properties`, com as que já eram públicas: valem só para quem mantém o `docker-compose.yml` antigo.
- Os perfis `-P prd`, `-P test` e `-P mirror` usam arquivos `.properties` que não são versionados.

## Backend

Os pacotes são por funcionalidade, em `org.forpdi.*` (core, planning, dashboard, system) e `org.forrisco.*` (core, risk). Cada uma tem a entidade `X`, a regra de negócio `XBS` e o `XController`. Não há camada DAO: os `XBS` montam `Criteria` do Hibernate direto no `dao` genérico. O ForRisco depende do core do ForPDI.

As classes base vêm do `vraptor-boilerplate` (pacote `br.com.caelum.vraptor.boilerplate`): `HibernateBusiness`, `SimpleLogicalDeletableEntity`, `PaginatedList` e o `AbstractController` que o `org.forpdi.core.abstractions.AbstractController` estende. Os fontes aparecem em `libs/boilerplate/target/upstream` depois do build de `libs/`.

Para substituir um componente de biblioteca, use `@Specializes`, ou `@Alternative` com `@Priority` se ele próprio for `@Alternative`. Confira no WildFly: uma substituição ignorada não gera erro.

### Requisições

- As rotas são anotações nos métodos (`@Get(BASEPATH + "/plan")`) e ficam sob `/plataforma-for/api`.
- As chaves do JSON enviado precisam ter **o mesmo nome dos parâmetros do método**: `{"policy": {...}}` para `savePolicy(Policy policy)`. Renomear um parâmetro quebra o frontend.
- A resposta é `{success, message, error, data}`, mais `total` em listas. `fail(msg)` responde 400 e erro de validação responde 409.
- `fail()` não interrompe o método: use `return` em seguida. `success("texto")` põe a string em `message`, não em `data`.
- **Mensagem de exceção não chega ao cliente**, exceto a de `BusinessRuleException`. Lance-a para regras de negócio e use `fail(ex)` no `catch`.
- A base da paginação varia por endpoint (alguns começam em 0, outros em 1). Confira o `XBS`. O `SecurityFilter` recusa `page`, `pageSize` e `limit` fora do limite.
- O `SecurityFilter` também recusa requisições de outros sites e corpos que não sejam JSON ou formulário.
- PDFs são enviados com `sendPdf`.

### Autorização

- **Toda rota declara quem pode acessá-la:** `@Permissioned` (sem argumentos, exige apenas login), `@PublicAccess` ou `@InternalTask` (tarefas agendadas, com chave gerada na inicialização). Sem anotação, o acesso é negado.
- As rotas abertas do painel da comunidade só respondem sem login se `Company.showDashboard` estiver ligado: confira com `PlanBS.isPanelEnabled()` ou `isPublic(...)`.
- O acesso é liberado se o nível do usuário for suficiente **ou** se ele tiver qualquer uma das permissões listadas. A recusa responde 401, não 403.
- Nível e permissões são lidos a cada requisição e valem só para a instituição atual.
- O que o usuário pode fazer com um nível, meta ou anexo do ForPDI é decidido por `LevelAccessPolicy`. Quem é responsável por uma meta só informa o resultado dela.
- Dados pessoais de usuários só saem para a própria pessoa, para o administrador do sistema e para gerentes ou quem tem permissão de ver ou administrar usuários. Para estes, só se a conta for exclusiva da instituição (`UserBS.isExclusiveAccount`): use `UserController.profileOf`.
- `UserAccessPolicy` decide quem edita um usuário. Ninguém troca a senha de quem tem mais permissões, e o nível gravado em `User` só conta para o administrador do sistema: use `accessLevelIn`.
- Uma permissão nova precisa ser registrada em `PermissionFactory` e espelhada em `frontend-web/jsx/planning/enum/PermissionsTypes.json`.
- Permissões e tipos de atributo são gravados no banco pelo **nome canônico da classe**. Mover ou renomear essas classes quebra dados existentes.

### Autenticação

- O login grava o cookie `plataforma_for_acesso` (HttpOnly, `SameSite=Strict`), que só exige HTTPS de quem acessa por HTTPS. O `undertow-handlers.conf` completa a proteção dos cookies. O frontend nunca vê o token, e o banco guarda só o resumo dele.
- Trocar a senha encerra as sessões. Senhas usam `PasswordHasher` e tokens usam `SecureTokens`: não crie outro mecanismo.
- A senha definida por um administrador só vale na instituição dele (`User.passwordCompany`), até a pessoa criar outra pelo link do e-mail. A definida pelo administrador do sistema vale em todas.
- Quem já tem conta em outra instituição pode ser vinculado sem aceitar. Até entrar (`CompanyUser.confirmed`), os administradores só veem nome, e-mail, foto e setor. Podem mudar o nível de acesso e bloquear a conta na instituição, mas não os dados dela.
- Trocar o e-mail não prova que o endereço é da pessoa. Por isso, uma conta vinculada por outra instituição só entra nela com `User.emailVerified`, que a recuperação de senha e o convite aceito marcam. A regra fica em `UserBS.hasProvedIdentity`.
- `AccessAttempts` limita as tentativas em memória, por processo. A tentativa é reservada **antes** de conferir a senha.
- Links em e-mails e avisos são montados no servidor. Não aceite endereços da requisição.

### Multi-tenancy

O tenant é a `Company`, resolvida pela correspondência exata entre o header `Host` (com a porta) e `CompanyDomain.host`. Injete com `@Inject @Current CompanyDomain domain`, que é `null` quando nenhum domínio corresponde.

**O `TenantAwareDAO` é a rede de segurança.** Ele substitui o `HibernateDAO` injetado e impede ler ou gravar registros de outra instituição:

- `exists(id, X.class)` devolve `null` se o registro for de outra instituição.
- Uma consulta que carrega um registro alheio lança `TenantViolationException`, e a requisição falha. **Continue filtrando** por `company` com `Restrictions` ou `CriteriaCompanyFilter`.
- Uma gravação falha se o registro ou alguma associação dele for de outra instituição, inclusive em cascata (`TenantWriteListener`).
- Projeções, `count` e SQL direto **não** passam por essa conferência.
- As tarefas agendadas criam o próprio `HibernateDAO` e não têm a proteção.
- `CriteriaCompanyFilter` também esconde planos arquivados ou excluídos de quem não está autenticado.

**Entidade nova:** registre em `TenantOwnership` como chegar à instituição dona. Só as entidades raiz têm `company` (`PlanMacro`, `Structure`, `Policy`, `Process`...); as demais chegam a ela por associação.

### Persistência

- Toda entidade nova precisa de um `<mapping>` em `hibernate.cfg.xml`.
- O schema evolui por `hbm2ddl.auto=update`, sem migrations. Renomear ou remover colunas exige SQL manual.
- A exclusão é lógica: `setDeleted(true)` e `persist`. Toda consulta precisa filtrar `deleted = false`, e `exists()` também devolve registros excluídos.
- Cada `persist` é uma transação própria. Para operações atômicas, use `this.transactions.run(() -> { ... })`: um erro desfaz tudo. Envie e-mails e respostas depois dela.
- Saldos de orçamento são sempre calculados por `BudgetBS`, nunca com valores do cliente.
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

### Arquivos, backup e PDF

- `FileStorage` é o único caminho para gravar arquivos enviados: gera o nome e confere o tipo. As imagens são públicas e ficam em `/upload`, que o `yarn dev` não serve e onde o Apache recusa qualquer outro tipo. Os anexos ficam em `store.files` e saem por `/api/file/{id}` (`ArchiveBS.linkOf`), só para quem participa da instituição. `LegacyUploads` move para lá, a cada inicialização e enquanto o `SecurityFilter` responde 503, os anexos das versões anteriores. `LegacyPictures` dá um nome aleatório às imagens antigas, troca o endereço em todos os textos e anota os nomes em `store.files`. Nenhum original é apagado enquanto algum texto puder citá-lo.
- Ao excluir ou trocar um registro que cita um anexo, chame `ArchiveBS.release` e, no fim da operação, `deleteReleased`, que exclui o anexo se ninguém mais o usar. A exclusão é lógica: o anexo deixa de abrir, mas o arquivo continua no disco. Não apague arquivos por causa do que uma tela deixou de enviar. Entidade nova com `fileLink` entra em `ArchiveBS.CITING`.
- Datas digitadas ou exibidas usam `BrazilianDate`. `GeneralUtils.DATE_FORMAT` mudou de formato nas versões novas do Java.
- `SafeLinkListener` recusa a gravação de links com esquemas diferentes de `http` e `https`.
- `BackupAndRestoreHelper` exporta e importa **somente dados do ForPDI**, entidade por entidade. Uma entidade nova ligada a `PlanMacro` precisa ser incluída à mão na exportação e na importação.
- `PDFgenerate` gera os PDFs dos dois módulos. As imagens passam por `PdfImages`, e as de outros sites, por `ExternalImages`, que não deixa o texto de alguém alcançar a rede interna. As fontes vêm de `PdfFonts`.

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

### Segurança na tela

- HTML vindo da API só entra na página por `sanitizeHtml` ou `markdownToHtml`, e links digitados por `safeUrl` (`jsx/core/util/Html.js`). Para mostrar só o texto de um HTML, use `htmlToText`, nunca `$(html)`: o jQuery monta o que recebe. Um teste procura `dangerouslySetInnerHTML`, `innerHTML`, `$(...)` e `eval` sem tratamento.
- A CSP (`conf/plataforma-for.conf`) só permite scripts do próprio domínio e de `www.gstatic.com/charts/`, usado pelos gráficos. Não coloque scripts no `index.html` nem recursos de outros sites.

### Mensagens e estilos

- Os textos da interface ficam **no backend**, em `src/main/resources/properties/messages.properties` (acentos como `\uXXXX`), e podem ser sobrescritos por instituição. Use `Messages.get(chave)` para string e `Messages.getEditable(...)` para elemento editável.
- Um partial SCSS novo precisa ser importado em `sass/theme-default.scss`. Não edite `sass/bootstrap/`; use `sass/dependencies/_bootstrap-variables.scss`.

## Problemas conhecidos

- O histórico de monitoramento (`MonitorHistory`) conta os meses de 0 a 11, e o de riscos (`RiskHistory`), de 1 a 12. Cada gráfico espera o formato do seu.
- Colaboradores podem registrar, editar e excluir monitoramentos, incidentes e contingências de qualquer risco da instituição. É o comportamento previsto na tela.
- O Bootstrap 3 não é um pacote: `jsx/vendor/bootstrap` tem cópias, sem alterações, dos três componentes da versão 3.4.1 que as telas usam, porque o botão e as dicas de contexto têm falhas sem correção. Como é cópia, o Dependabot não avisa de falhas novas nela.
- O Quill 1 tem um alerta sem correção disponível. O HTML que as telas entregam ao editor passa pela `sanitizeHtml`. O que a pessoa cola é limpo pelo navegador, não por ela.
- React 15, Bootstrap 3, Quill 1, Hibernate 5.6, iText 5 e VRaptor 4 não têm mais suporte dos autores. Falhas novas neles não terão correção: a saída é substituí-los.
- O carregador dos gráficos (`www.gstatic.com/charts/loader.js`) é o único código de fora e não tem integridade conferida. A versão dos gráficos é fixa (`chartVersion`).
