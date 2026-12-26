# TOMI Task — renomear módulos Maven para Lingote

## Objetivo e contrato observável

Renomear diretórios e `artifactId`s dos módulos Maven próprios com prefixo
`nexus-` para `lingote-`. Preservar os seis grupos agregadores e as dependências
internas. Todos os caminhos `<module>` devem existir. Pacotes Java, `groupId`s,
APIs e comportamento de runtime permanecem iguais.

## Responsabilidades e arquivos afetados

Os agregadores `buildsupport`, `assemblies`, `components`, `plugins`,
`testsuite` e `thirdparty-bundles` mantêm suas responsabilidades. Foram
renomeados 88 diretórios, atualizados 116 `artifactId`s e 861 referências
internas nos POMs. Também mudaram as features Karaf, coordenadas Maven usadas
por bootstrap/Pax Exam, `package.json`, `yarn.lock`, scripts de build,
referências em documentação/comentários, `project.aicp` e `MUDANCAS.md`.

## Ferramentas

- Maven Wrapper 3.9.6 e Java 17.0.20.
- Teste estrutural em Python 3, sem dependências externas.
- Yarn 3.2.3, versão declarada em `package.json`, executada pelo pacote
  `@yarnpkg/cli-dist` via `npm exec`, sem instalação global.

## Comandos e resultados

- RED inicial: `python3 tests/lingote_module_layout_test.py` encontrou 116
  `artifactId`s, 861 referências Maven internas e 88 caminhos com `nexus-`.
- GREEN final: `python3 tests/lingote_module_layout_test.py` — 8 testes OK,
  cobrindo POMs, caminhos, workspaces, features, helpers de distribuição e
  seletores de módulos no `nxrm.groovy`.
- Maven: `./mvnw -Dpublic validate` — BUILD SUCCESS nos 117 projetos do
  reactor após a renomeação.
- Yarn: `YARN_ENABLE_SCRIPTS=false npm exec --yes
  --package=@yarnpkg/cli-dist@3.2.3 -- yarn install --immutable` — sucesso;
  lockfile imutável e consistente, scripts das dependências desativados.
- `git diff --check` — sem erros de whitespace.

## Limites observados

O frontend Maven foi alinhado com Yarn 3.2.3 usando Corepack e
`nodeLinker: node-modules`. O primeiro teste com Corepack e Plug’n’Play falhou
porque o Corepack não podia resolver sua própria dependência no ambiente PnP;
com o linker configurado, o módulo `lingote-ui-plugin` compilou.

Os nomes npm `@sonatype/*` e os caminhos sob `private/` mencionados por dois
scripts foram preservados. Os caminhos `private/` não existem neste export OSS.
As licenças e os avisos de copyright existentes foram preservados; ver
`MUDANCAS.md`. Consumidores externos das coordenadas Maven podem precisar
atualizar `artifactId`s.

# Handoff — segurança, Kubernetes e GitHub Actions

## Objetivo e contrato observável

Adicionar um workflow que builda/testa o reator, outro que faz scan de
vulnerabilidades e configurações, alinhar o toolchain Maven com Yarn, e
registrar limites confirmados de CVEs e HA do OSS. Não anunciar CVEs corrigidas
sem análise do código e não iniciar múltiplos writers sem contratos validados.

## Arquivos e responsabilidades

- `.github/workflows/build-test.yml`: Java 17, testes Python e build/teste
  Maven.
- `.github/workflows/security-scan.yml`: Trivy em dependências, configurações
  e segredos, com SARIF para GitHub Code Scanning.
- `pom.xml`, POMs de UI, `.yarnrc.yml` e CSS de Rapture, CoreUI, onboarding e
  example-content:
  Corepack 0.31.0/Yarn 3.2.3 com linker `node-modules`; o nome do CSS acompanha
  o `artifactId` renomeado para não quebrar o goal Maven de agregação CSS.
- `SEGURANCA-HA.md`: estado upstream, CVE de produto confirmada, Harbor HA e
  restrições de cluster deste código OSS.
- `tests/automation_contract_test.py`: contratos dos workflows e toolchain.

## RED, GREEN e verificação

- RED: `python3 tests/automation_contract_test.py` falhou antes dos workflows
  e da configuração Corepack existirem.
- GREEN: `python3 -m unittest discover -s tests -p '*_test.py'` passou com 18
  testes após os contratos dos assets renomeados.
- `./mvnw -Dpublic validate` passou após as mudanças Maven.
- `./mvnw --batch-mode --no-transfer-progress -Dpublic -DskipTests -pl
  components/lingote-ui-plugin -am compile` passou após configurar
  `nodeLinker: node-modules`.
- `./mvnw --batch-mode --no-transfer-progress -Dpublic -pl
  components/lingote-ui-plugin -am test` passou: 149 Jest tests e o teste Java
  do módulo UI.
- `./mvnw --batch-mode --no-transfer-progress -Dpublic -DskipTests -pl
  components/lingote-rapture compile` passou; webpack completou e o asset CSS
  nomeado após o `artifactId` foi processado.
- `git diff --check` e parsing YAML/XML passaram.
- `clean install -Dpublic` percorreu todo o reator e encontrou CSS-fonte ainda
  com nomes Nexus em CoreUI e onboarding. Os nomes foram corrigidos e os assets
  foram cobertos por teste. Retomadas Maven desde CoreUI e onboarding passaram
  até o fim dos 117 projetos (`BUILD SUCCESS`); o build limpo inicial validou
  os módulos anteriores a CoreUI.

## Limites e riscos

O CVE-2026-3438 afeta Nexus 3.0.0–3.90.x e tem correção upstream desde 3.91.0;
portanto esta base `3.76.1-01` continua vulnerável a essa CVE de produto. O
workflow Trivy cobre vulnerabilidades detectáveis em dependências e também
misconfig/segredos, não advisories específicos implementados no código do
Nexus. O scan completo será executado pelo workflow no GitHub, não foi
executado localmente porque Trivy não está instalado.

O modo `nexus.clustered` do OSS lança erro por HA-C legado sem suporte. HA
ativa/ativa foi documentada como não implementada; Harbor depende de componentes
stateless e serviços externos HA, não reproduzíveis por simples réplicas aqui.
Nenhum código C foi adicionado.

Trivy não está instalado localmente; o scan de segurança será executado pelo
workflow no GitHub. Foram ignorados `.yarn/cache/` e classes Groovy geradas para
que builds locais não incluam artefatos no diff.

# Handoff — backports de CVEs de produto

## Objetivo e estado

Confrontar advisories oficiais do Nexus com o código OSS 3.76.1-01, corrigir
falhas reproduzíveis sem copiar implementação EPL upstream e registrar
aplicabilidade, testes e pendências. Esta rodada é parcial; o inventário
consultável está em [CVE-STATUS.md](CVE-STATUS.md).

## Frentes concluídas

- XSS: CVE-2026-3438, CVE-2026-7308, CVE-2026-97667 e CVE-2026-17596.
- Autorização e privilégios: CVE-2026-14644, CVE-2026-17601, CVE-2026-113367
  e CVE-2026-113368.
- Sessão/token: CVE-2026-154392.
- Execução de tarefas: CVE-2026-3199, filtrando propriedades internas
  pontuadas enviadas por clientes antes de configurar tarefas.
- Reflexão ExtDirect: CVE-2026-97666, validando nomes e tipos de facet antes
  de aplicar filtros.
- CVE-2026-136953 recebeu mitigação parcial em `BaseUrlManagerImpl`: com Base
  URL configurado, hosts/portas divergentes são ignorados. Cache-control das
  respostas e deployments sem Base URL continuam pendentes.

## Verificações executadas

- Core: 65 testes de token; Security: 35 testes de token/principals.
- `PrivilegeApiResourceTest`: 20 testes.
- `CapabilityResourceSensitiveTypeTest`: 4 testes; a verificação CoreUI mais
  ampla passou com 77 suítes Jest e 753 testes, incluindo os testes Java de
  capability.
- CVE-2026-113368: 11 testes de permission checker, 14 de manager REST, 9 de
  group facet, 22 de manager e 7 de `RepositoryUiService`.
- `TaskComponentTest`: 8 testes.
- `RepositoryUiServiceTest`: 11 testes.
- Testes de `BaseUrlManagerImpl`: 14 casos passaram com classpath compilado
  diretamente; o alvo Maven convencional não resolveu
  `groovy-eclipse-batch:3.0.13-02` no Maven Central.
- `git diff --check` passou após as correções.

## Limites

CVE-2026-10748/CVE-2026-136954 e CVE-2026-17603 não tiveram caminho remoto
vulnerável confirmado nesta exportação OSS; CVE-2026-113374 (Rut Auth) também
não aparece no código. CVE-STATUS.md lista essas evidências e as advisories
confirmadas ainda pendentes, incluindo SSRF, sessão, role management e
onboarding. Não declarar o Lingote livre de CVEs nem iniciar HA até fechar essa
lista com análise e validação próprias.

# Handoff — rodada paralela de backports de dezembro de 2026

## Objetivo e estado

Fechar as CVEs aplicáveis identificadas contra a base OSS `3.76.1-01`, sem
copiar código EPL do upstream, registrar exclusões e fazer commits
Conventional com quatro ou mais tópicos `*`. As correções listadas em
[CVE-STATUS.md](CVE-STATUS.md) estão integradas; esta auditoria ainda não
repassou as 79 advisories inteiras e não significa “sem CVEs”.

## Frentes desta rodada

- Webhook SSRF, proxy SSRF/redirect, verificação de certificado e SMTP: bloquear
  destinos não autorizados, limitar secrets em destinos alterados e remover
  detalhes de rede das respostas SMTP.
- API key, tentativas de autenticação, realms, sessões, roles e capabilities:
  endurecer entropia, limitação, autorização, revogação e mascaramento de
  secrets em REST/CoreUI.
- Repositórios, onboarding, scripts, grupos e Maven: autorizar pelo objeto
  efetivo, validar estado de onboarding, respeitar a configuração de scripts,
  exigir permissão direta para detalhes de membro e limitar/reparar metadados
  POM existentes.
- Host header: limpar BaseUrlHolder em threads reutilizadas, validar
  autoridades, marcar respostas de origem request e impedir cache compartilhado.
- CVE-STATUS.md registra exclusões por versão/funcionalidade OSS e fontes dos
  advisories.

## Verificações registradas

- `RepositoryUiServiceTest`: 19 testes.
- Capability REST: 5 testes de secrets e 4 de autorização sensível; CoreUI:
  11 testes de capability.
- Maven: 1.979 testes na suíte; conjunto focado após os testes adicionais de
  escopo/cancelamento/idempotência da tarefa: 19 testes.
- Repository details: `RepositoryManagerRESTAdapterImplTest` 16 e
  `RepositoriesResourceTest` 2.
- Base URL/filtro/web resources: 18 + 5 + 2 testes.
- SMTP manager e API: 17 testes; onboarding: 30; scripts REST/task: casos
  focados passaram. A suíte completa de script plugin ainda tem um erro de
  Shiro preexistente.
- Proxy view: 155 testes. Chaves API: 95. Security: 347; roles: 360.
- `git diff --check` passou após as alterações integradas.

## Operação e limites

Depois do upgrade, executar a tarefa visível
`Maven - Repair oversized POM attributes` com `All repositories` para reparar
componentes antigos usados pelo browse/search. É idempotente. Com Base URL não
configurado, Host válido ainda pode compor a resposta da própria requisição,
mas respostas derivadas desse Host são privadas e não destinadas a cache
compartilhado.

Alguns módulos tiveram somente testes focados; não houve um `clean install`
integral depois de todos os backports. Revisar `CVE-STATUS.md` antes de iniciar
HA; manter Trivy e o build/test workflow separados da análise de CVEs de
produto. Não anunciar o fork como livre de CVEs.

# Handoff — concorrência e exclusão de instância PostgreSQL

## Objetivo e contrato

Aplicar princípios de disponibilidade do Harbor sem anunciar active/active que
o OSS não implementa. Limitar crescimento da fila de flush da busca e impedir
que dois processos iniciem o mesmo datastore PostgreSQL ativo. H2 e a execução
com um único processo mantêm o caminho existente.

## Implementação

- `SearchEventHandler` limita a fila de triggers de flush com
  `nexus.search.event.handler.flushQueueCapacity` (0 deriva de
  `flushPoolSize`), mantém pedidos em `pendingRequests` quando um trigger é
  recusado e adiciona métricas de pedidos pendentes, rejeições e execução no
  chamador.
- `PostgresInstanceLock` usa advisory lock de sessão em conexão dedicada,
  adquirida antes do pool MyBatis. Conflito lança `DataStoreInUseException`,
  propagada pelo `DataStoreManagerImpl` para falhar a fase STORAGE. A espera
  passiva é opt-in via `lingote.datastore.instanceLock.waitSeconds` (padrão 0)
  e pode ser interrompida no shutdown. Na perda do lock, o pool é fechado e o
  lifecycle solicita saída do processo. A trava não coordena o blobstore nem
  torna o sistema active/active.
- `SEGURANCA-HA.md` e `project.aicp` registram limites, contrato e verificações.

## Verificações

- `./mvnw --batch-mode --no-transfer-progress -o -Dpublic -pl
  components/lingote-repository-content test`: 285 testes, zero falhas, 3
  ignorados (288 casos totais).
- `./mvnw --batch-mode --no-transfer-progress -o -Dpublic -pl
  components/lingote-datastore-mybatis test
  -Dtest=PostgresInstanceLockTest,MyBatisDataStoreInstanceLockTest,PostgresInstanceLockPostgresTest`:
  22 testes, zero falhas, 5 ignorados.
- `./mvnw --batch-mode --no-transfer-progress -o -Dpublic -pl
  components/lingote-datastore,components/lingote-datastore-mybatis install`:
  BUILD SUCCESS; 21 testes no datastore e 43 no MyBatis, zero falhas e 5
  ignorados.
- `DataStoreManagerImplTest`: 10 testes, zero falhas.
- `git diff --check`: passou.

## Limites

Os testes opcionais que precisam de PostgreSQL foram ignorados nas execuções
locais reproduzidas nesta rodada; não foi validado aqui um processo Nexus
completo contra PostgreSQL. O lock detecta perda periodicamente (intervalo de
5 segundos) e fecha o pool/solicita shutdown; não há fencing token por
transação. A espera passiva não elimina a janela entre a perda do lock e o
shutdown completo do ativo. O tempo para expirar sessão morta depende dos
keepalives TCP do PostgreSQL. Ainda faltam coordenação do blobstore, barramento
distribuído, replicação de cache e suporte active/active. Não há medição de
carga real do Elasticsearch.

# Handoff — container packaging for Lingote

## Objective and observable contract

Build a packaging-only OCI image from the assembled `lingote-base-template`
ZIP, retain the bundle's `OSS-LICENSE.txt` and `NOTICE.txt`, and withhold the
workflow artifact unless `/service/rest/v1/status` responds with HTTP 200.
Publishing is not configured: no ECR OIDC role for `urupema/lingote` has been
verified.

## Implementation

- `packaging/oci/Dockerfile` unpacks the built ZIP, copies the notices to
  `/usr/share/doc/lingote`, uses UID/GID 200 and keeps runtime data at
  `/lingote-data`.
- `.github/workflows/container-image.yml` assembles the ZIP on a published
  release or manual dispatch, builds and starts the OCI image, then saves it as
  a short-lived workflow artifact only after its REST status check passes.
- `tests/container_image_contract_test.py` covers the packaging boundary,
  license files, runtime user/data path, and workflow behavior.

## Verification

- Contract test was first run before the startup gate existed and failed at the
  expected missing `/service/rest/v1/status` assertion (RED).
- `python3 -m unittest tests/container_image_contract_test.py`: 7 tests passed
  after adding the workflow startup check (GREEN).
- `python3 -m unittest discover -s tests -p '*_test.py'`: 25 tests passed.
- `git diff --check`: passed.
- `docker build --file packaging/oci/Dockerfile --tag
  lingote-nexus-oss:review target/image-context`: built a 655,858,454-byte
  image as UID/GID 200; license and notice files are readable.
- Local startup smoke (`timeout 30 docker run --rm --name
  lingote-startup-smoke -p 18081:8081 lingote-nexus-oss:review`) failed with
  exit 255. Nexus reports Guice `NullInjectedIntoNonNullable` during bootstrap
  and never serves the status endpoint. The release workflow now fails at this
  gate instead of preserving a broken image as an artifact.

## Blockers and next steps

- The Nexus bootstrap and three `RepositoryPrivilegeApiResourceTest` errors
  are repaired. The local container now starts and serves its REST status.
- The Trivy workflow no longer fails on Maven Central HTTP 429. It still exits
  1 under the configured vulnerability finding gate; inspect those findings
  before considering merge.
- Infra PR #209 has merged the ECR repository and OIDC push/pull roles, but its
  `apply-aws` run is waiting for the required environment approval. No image
  publication or live registry deployment has been confirmed yet.
- Deployment still needs the approved IAM apply, a cluster workload and
  Gateway route, SOPS-backed Forja management credentials, public DNS, and
  production adapter configuration. The earlier DNS lookup was NXDOMAIN.


## Handoff update — bundle runtime and CI

### Observed failures and TDD

- Claude Code investigation (read-only, tomi-coder-develop) traced the image
  startup failure to the Maven bundle IDs `org.sonatype.nexus.lingote-siesta`
  and `org.sonatype.nexus.lingote-repository-content`, while the base feature
  and two component POMs still target the old fragment hosts.
- `python3 tests/lingote_module_layout_test.py
  LingoteModuleLayoutTest.test_osgi_fragment_hosts_match_renamed_bundle_ids`
  is an intentional RED: it found seven stale Siesta fragment entries and two
  stale repository-content entries.
- CI logs confirm three `RepositoryPrivilegeApiResourceTest` methods fail with
  `UnavailableSecurityManagerException`. This fixture does not bind a Shiro
  Subject after the production permission check was added.
- CI logs first confirmed the invalid Trivy tag `0.77.0`; it is now
  `v0.77.0`, and the SARIF upload checks for an existing report.
- After that fix, Trivy reached Maven dependency resolution and failed on
  Maven Central HTTP 429 for the first-party
  `org.sonatype.nexus:lingote-repository-content:3.76.1-01` POM. The scan
  workflow now installs the Maven reactor, uses Trivy's offline scan option
  from `trivy.yaml`, and skips generated build directories. The updated
  automation contract passes locally (10 tests). The latest GitHub run
  installs the reactor and completes Trivy without the Maven Central 429;
  Trivy exits 1 under the configured finding gate and uploads SARIF. GitHub's
  Trivy check reports no new alerts in code changed by the PR.
- Full local Python suite: 25 tests pass and the new OSGi contract fails as
  expected. `git diff --check` passes.

### Current blockers

The required corrections to `feature.xml`, two POMs and the Java security test
are EPL-1.0-derived. The exact `REMOVE_LICENSE_BLOCK_EXPLICIT` authorization
has been requested and is pending. AWS access for the requested cluster
verification is expired; permission to start `aws login` for
`ClusterApiTunnel` is also pending. The updated scan configuration is verified to avoid the 429 but remains red
under the finding gate. No image has been published and no cluster/DNS changes have
been applied.

## Handoff — bootstrap fix and local startup verification

### Implemented slice and TDD

- `WebSecurityModuleBootstrapTest` builds the security module with the
  production `WireModule`, `TimeTypeConverter`, default properties and a Sisu
  locator, without `SpaceModule`. Before the source fix, requesting
  `WebSecurityManager` failed with Guice `NullInjectedIntoNonNullable` for the
  `AuthenticationAttemptGuard` constructor parameter.
- `WebSecurityModule` now explicitly binds `AuthenticationAttemptGuard` as a
  singleton before eagerly constructing `NexusWebSecurityManager`. The guard no
  longer has class-level `@Named`, because production owns the explicit
  binding; retaining the index annotation caused duplicate bindings in tests
  that use `SpaceModule`. Constructor property annotations remain unchanged.
- Updated `project.aicp` with `@resolver edit-security-bootstrap` and the
  `web-security-explicit-bindings` invariant. The OCI task now records the
  runtime evidence and deployment blockers.

### Verification

- `./mvnw --batch-mode --no-transfer-progress -o -Dpublic -pl
  components/lingote-security clean test`: 372 tests, 0 failures, 0 errors,
  1 skipped.
- `./mvnw --batch-mode --no-transfer-progress -o -Dpublic -pl
  components/lingote-repository-services test
  -Dtest=RepositoryPrivilegeApiResourceTest`: 17 passed.
- `./mvnw --batch-mode --no-transfer-progress -o -Dpublic -DskipTests install
  -pl assemblies/lingote-base-template -am`: 88-module reactor BUILD SUCCESS.
- Refreshed `target/image-context/lingote-base-template-3.76.1-01.zip`; SHA-256
  `d01e8e6e59f72c41822040033e1feac863454478aad32bbb42be9fbe694d82be`.
- `docker build --no-cache --file packaging/oci/Dockerfile --tag
  lingote-nexus-oss:review target/image-context`: succeeded.
- Local container smoke: `GET /service/rest/v1/status` returned HTTP 200 and
  logs reported `Started Sonatype Nexus OSS 3.76.1-01`.

### Outstanding work

- Run full Python tests and repository validation, then update PR #2 with these
  changes. The Trivy job still exits 1 under its vulnerability finding gate,
  although code scanning reported no new alerts in changed lines. Investigate
  the findings before merge; do not bypass the gate.
- The GitHub `apply-aws` run for Infra PR #209 is pending its required
  environment approval. After that, publish the image, add a single-instance
  persistent workload and registry route in Infra, configure the Forja secret
  through SOPS, merge and release the corresponding Infra version, and verify
  public DNS plus Docker login/push/pull and Forja image/run operations against
  the live Lingote endpoint.

### License Check

Produced under the user's explicit `REMOVE_LICENSE_BLOCK_EXPLICIT` marker.
The Nexus-derived source and regression test retain EPL-1.0 notices; downstream
redistribution remains subject to EPL-1.0 obligations.

### AICP Check

`project.aicp` existed and guided the security module/bootstrap and OCI task.
Added the security bootstrap resolver, recorded its test and invariant, and
updated the task evidence. Ran the focused Maven tests and full 88-module
assembly build; full Python and final AICP/path checks are still due.

## Handoff — verified ECR publication path

### RED → GREEN

- Extended `test_workflow_publishes_only_from_manual_main_dispatch_with_valid_tag`
  before changing the workflow. It failed because the current workflow had no
  immutable `image_tag` input or ECR push path.
- `.github/workflows/container-image.yml` now accepts a required image tag for
  manual dispatch, rejects dispatches outside `main`, validates the Docker tag,
  builds and smoke-checks the image first, then assumes
  `urupema-lingote-push` through GitHub OIDC and pushes to the `lingote` ECR
  repository. The existing published-release event still builds and archives
  the verified image without attempting the main-only OIDC role.
- The input test passes. `python3 tests/container_image_contract_test.py`
  passes (7 tests), the full Python suite passes (26 tests), and PyYAML parses
  the workflow. No ECR push has run because the AWS role apply is still waiting
  for its GitHub environment approval.
- Added the `lingote-ecr-publishing` invariant to `project.aicp`.

### Vulnerability-gate evidence

A local Trivy 0.77.0 vulnerability-only scan used the warmed Maven repository,
Trivy cache and the same generated-directory exclusions as CI. It reported
6,172 duplicated dependency findings across module POMs, representing 264
unique CVEs: 254 Critical, 2,634 High, 2,775 Medium and 509 Low rows. 261 of
the unique findings list fixed versions. This is a repository-wide dependency
baseline, not evidence that the registry-specific patch introduced those
findings. The SARIF says no new alerts in changed code; the CI gate still exits
1. Keep the PR draft and do not suppress these findings without a reviewed
baseline or dependency remediation.

### Remaining gates

- The current GitHub Build and Vulnerability scan runs were still in progress
  when this update was written; the next head will restart them after this
  workflow change is pushed.
- ECR/IAM PR #209 is merged but its `apply-aws` run remains in GitHub's
  `waiting` state on the configured environment approval. Do not bypass it.
- A healthy local image is ready for a later manual ECR dispatch after merge
  and IAM apply. The cluster workload, Nexus Docker hosted repository setup,
  SOPS credentials, Gateway/DNS, Forja production configuration and real
  Docker login/push/pull are not yet implemented or verified.

## Handoff — CI script privilege fixture

GitHub's 117-module build found one more existing fixture error:
`ScriptPrivilegeApiResourceTest.testUpdatePrivilege_script` called the
production permission check without a Shiro subject. Reproduced locally before
editing: 4 tests ran, 1 error with `UnavailableSecurityManagerException`.

Bound a mocked subject for the fixture lifetime and unbound it in `@After`,
then added an unauthorized script privilege regression. A caller that lacks the
proposed permission receives 403, and the privilege definition remains
unchanged. Verification:

- `./mvnw --batch-mode --no-transfer-progress -o -Dpublic -pl
  plugins/lingote-script-plugin test -Dtest=ScriptPrivilegeApiResourceTest` —
  5 passed.
- The full 117-module CI build must be rerun on the pushed commit.

## Handoff — Docker Compose local runtime

Added `compose.yaml` for the existing packaging-only image. The service runs as
UID/GID 200, persists `/lingote-data` in a named volume, maps ports 8081 and
5000, checks `/service/rest/v1/status`, and gets 120 seconds for shutdown.
`prepare-compose-context.sh` reuses one built assembly ZIP or builds the
`lingote-base-template` reactor and stages only the ZIP, Dockerfile and
registry bootstrap script under `target/image-context`.

### RED → GREEN and verification

- Added Compose and context-helper contract tests first. RED: both failed
  because the Compose file and helper did not exist.
- `python3 -m unittest discover -s tests -p '*_test.py'` — 33 tests passed.
- `docker compose config --quiet` and `sh -n
  packaging/oci/prepare-compose-context.sh` passed.
- Prepared the context, built with `docker compose build lingote`, started the
  service, observed `healthy` and HTTP 200 from `/service/rest/v1/status`, then
  stopped the container. The named data volume remained present.

### Limits

Compose is a single-instance local setup using embedded H2. Port 5000 is mapped
but Docker pushes require a Docker hosted repository to be configured first.
This is not an active/active deployment. Container workflow and bootstrap
changes were already present in the worktree and were included with this task.

## Handoff — publish main images to ECR

Changed `container-image.yml` so every push to `main` builds and REST-smoke-tests
the image, then publishes it to the existing Lingote ECR repository as the
immutable tag `main-<full commit SHA>`. Manual `workflow_dispatch` publication
remains available. The OIDC push role already trusts only `main` of
`urupema/lingote`.

RED: the new contract test failed because the workflow had no `push` trigger.
GREEN: `python3 -m unittest tests.container_image_contract_test -v` — 15 passed;
workflow YAML parsed and `git diff --check` passed.

This only makes a built image available in ECR. The runtime in this commit does
not implement Docker Registry v2: local Lingote 3.76.1-01 has no `DockerToken`
realm or Docker repository endpoint. The bootstrap script's mock tests are not
evidence of registry support. Automatic rollout to `ciagsaude-work01` still
needs its deployment channel; do not claim push/pull or restart behavior yet.

## Handoff — Trivy remediation (slice 1, not committed)

Policy unchanged: `trivy.yaml`, workflow severity/scanners/exit-code untouched,
no ignores. Base commit 05ee35eca4.

### Changes

- commons-lang 2.6 removed: 47 Java files moved to `commons-lang3`
  (`StringEscapeUtils` → `commons-text` `escapeHtml4`/`escapeXml10`,
  `getFullStackTrace` → `getStackTrace`). `lingote-common` now depends on
  `commons-lang3`.
- Same-line Maven bumps: jackson 2.22.4 (annotations 2.22, JAXB API excluded),
  BouncyCastle 1.87 (+ Karaf boot exports), commons-lang3 3.22.0,
  commons-text 1.15.0, commons-fileupload 1.6.0, commons-beanutils 1.11.0
  (managed globally), guava 33.8.0-jre, plexus-utils 3.6.1, rhino 1.7.15.1,
  jsoup 1.24.1, xmlunit 2.14.1, netty-all 4.1.142, postgresql 42.7.15, ant
  1.10.18, mybatis 3.5.20, velocity 2.4.1, jakarta.mail 1.6.8, Karaf 4.3.10,
  Jetty 9.4.58.
- Jackson 2.18+ sends null values through `_nullProvider`;
  `MapDeserializerSerializer` now sets `NullsConstantProvider.nuller()`.
  This was a real NPE, caught by the existing `MapDeserializerSerializerTest`.
- Frontend: Node v18.17.1 → v22.24.0 (fixed tar 8 / minimatch 11 need it).
  Workspace pins: babel 7.29.x, axios 1.22.0. Root `resolutions` raise the
  vulnerable transitive packages, and native builds of `tree-sitter*` are
  disabled (0.20.x does not compile on Node 22; the browser uses
  `web-tree-sitter`). The lockfile was regenerated with Corepack 0.31.0 /
  Yarn 3.2.3.
- Image: runtime stage runs `apt-get upgrade` and removes wget/GnuPG tools.

### RED → GREEN

- commons-lang contract (already in the worktree): RED on 2 POMs; GREEN.
- New version-floor, frontend-lockfile and Dockerfile contracts were written
  first. Each was RED, then GREEN.
- `python3 -m unittest discover -s tests -p '*_test.py'`: OK (2 skipped).
- `./mvnw --batch-mode --no-transfer-progress clean install -Dpublic`:
  BUILD SUCCESS. 5,708 JUnit tests with 0 failures, Jest 149 + 753 passed.
  `SystemInformationGeneratorImplTest` needs `mvn` on PATH.
- Trivy 0.77.0 source scan with the workflow flags. `~/.m2` must be mounted
  so offline mode can resolve the imported buildsupport BOMs. Result:
  6,172 → 921 (Yarn 212 → 0; C33 H130 M308 L450).
- Image scan: 172 → 88.

### Remaining blockers (next slices)

- Shiro 1.13 → 2.2.1 (564 source + 6 image): split modules need new OSGi
  bundles. `DefaultHashService` iterations/salt APIs changed, and they protect
  stored `$shiro1$` password hashes. This needs its own tested slice. The
  CVE-2026-56130 fix exists only in 3.0.0.
- logback 1.2.13 (252): fixes are in 1.3.16 or 1.5.34. Moving needs slf4j 2,
  pax-logging 2.3.x and a logback-access replacement for Jetty 9.
- Tika 1.28.4 (33 CRITICAL): 3.x imports `org.slf4j [2.0,3)`, so it depends
  on the logging slice.
- Jetty 9.4.58 (72): 9.4.60/9.4.63 are not on Maven Central. Jetty 12 needs
  a newer pax-web/Karaf line.
- Image only: elasticsearch 2.4.3 bundle (14), Karaf-bundled jline 3.21 and
  the pax-url-aether shaded commons-io/lang3/plexus. Ubuntu packages without
  a published fix: gnutls, glibc, gcc libs, openssl, dash, librtmp1 (curl),
  expat, systemd libs, gpgv (needed by apt).


## Trivy remediation state (2026-12-22)

The previous scan totals (source 921, image 88) were measured before updating
Tika to 3.4.0 and are not current totals. The focused MIME reactor passed (13
tests). A fresh Trivy 0.77.0 run could not finish because `/tmp` ran out of
space while downloading its database; rerun the unchanged workflow scan before
reporting counts. Shiro 2.2.1 and 3.0.2 migration attempts failed compilation or
test discovery due module/API changes. Logback 1.5 with SLF4J 2 and Jetty 12
remain separate migrations. The Trivy policy has not been weakened and merge
remains blocked.


The first CI run for the remediation commit exposed a clean-build error in
`DefaultMimeSupport`: Tika 3 moved `RESOURCE_NAME_KEY` to
`TikaCoreProperties`. Both uses now reference the new constant; a clean focused
Maven reactor completed successfully with 13 tests. The correction is committed
and pushed; the full CI build and Trivy workflow are being rerun.

## Frontend Trivy remediation update (2026-12-22)

- Reproduced 36 findings in `yarn.lock` with Trivy 0.77.0 before remediation,
  including a critical webpack finding and high findings in acorn, nanoid,
  parse5, postcss, serialize-javascript, SVGO and ws.
- Added Yarn resolutions at fixed releases for acorn, ajv, colord, css-what,
  moment, nanoid, parse5, postcss, postcss-selector-parser,
  serialize-javascript, source-map-js, SVGO, terser, webpack and ws. Two Ajv
  descriptors initially remained; after adding the missing range selectors,
  the full Trivy command with `--exit-code 1` returned 0.
- Did not change scanner severity, scanner types, `ignore-unfixed`, or add
  ignores. This cleans the dependency findings from the local scan; product
  code advisories and image/rollout checks remain distinct.
- `./mvnw --batch-mode --no-transfer-progress clean install -Dpublic`: BUILD
  SUCCESS, 118-module reactor. The first attempt failed only because one test
  invokes `mvn` and the host had only the wrapper; rerunning with the wrapper's
  Maven `bin` on PATH passed.
- `python3 -m unittest discover -s tests -p '*_test.py'`: 42 passed, 2 skipped.
- GitHub Trivy and build checks after pushing the lockfile update are pending.

## Handoff — Jetty Trivy remediation

GitHub Code Scanning alert #2573 on the PR merge ref identifies
`org.eclipse.jetty:jetty-security` 9.4.58.v20250814 (CVE-2026-10050, High),
with 9.4.63 listed as fixed. Updated the centralized `eclipse-jetty.version`
to 9.4.63 and pushed commit `5b3b256`. GitHub run #28 is pending. Local
Trivy could not reproduce the GitHub alert: its scan reported 0 vulnerabilities
both with and without development dependencies. The local Docker daemon became
unavailable before the Maven-populated scan could be repeated. Do not mark the
Trivy task complete or merge until the remote scan result and remaining alerts
are reviewed.

### Correction after run #29

The Jetty pin to 9.4.63 is not published in the configured Maven Central
repository. Both GitHub jobs failed resolving `org.eclipse.jetty:jetty-server:
9.4.63`; the Trivy job therefore never started its scan. Reverted that pin.
The CVE remains unresolved. Do not use the unpublished version or mark this
scan green. A Maven Central-compatible fix or tested migration to a supported
Jetty line is still required.

### Deterministic asset DAO fixture

GitHub run #30 hit a rare `DuplicateKey` in
`AssetDAOTestSupport.testAssetRecordsExist`: its two random asset paths could
collide on the `(repository_id, path)` unique key. Set explicit distinct paths
for the with-component and without-component fixtures. Verification:
`./mvnw --batch-mode --no-transfer-progress -o -Dpublic -pl
components/lingote-repository-content test
-Dtest=UnversionedAssetDAOTest#testAssetRecordsExist` — BUILD SUCCESS, 1 test
passed. The remote full build rerun still has no result; Trivy remains red.

## Logback dependency migration update (2026-12-22)

- Continued the migration without fetching upstream. Updated managed SLF4J,
  Logback and Pax Logging to 2.0.18, 1.5.34 and 2.3.4.
- Replaced the removed `logback-access` Jetty 9 integration with a local
  `RequestLog` adapter and access-event/configuration classes.
- Connected task logging to the real Logback `LoggerContext` owned by Pax
  Logging through an OSGi service. Added a standalone context path for existing
  non-OSGi tests. The context bridge test first failed against a stub, then
  passed after implementation.
- Focused checks passed: task logging 33/33 tests; Pax logging 18/18 tests.
  The broader 34-module Maven test reactor passed, and
  `./mvnw --batch-mode --no-transfer-progress -o -Dpublic -DskipTests install
  -pl assemblies/lingote-base-template -am` passed for 89 modules.
- The generated base-template ZIP passed `unzip -t` and contains both updated
  logging bundles. Docker is unavailable here, so an actual container startup
  smoke test could not be run. GitHub Trivy has not rerun yet; keep merge
  blocked until its findings are reviewed.

### GitHub run #33 correction

- Run #33's Trivy scan failed after it uploaded SARIF; policy and ignore
  settings stayed unchanged.
- The build failed in two `TaskLogCleanupTest` cases because the OSGi API was
  declared `provided` by task-logging and did not reach the downstream test
  runtime. Reproduced locally, changed `osgi.core` to a transitive compile
  dependency, and verified the 25-module task-logging consumer reactor:
  BUILD SUCCESS, 33 task-logging tests plus the cleanup plugin tests passed.
- Push the dependency-scope fix and rerun both PR checks. The PR cannot merge
  while Trivy is red.

## Trivy state after e676bbdf (2026-12-22)

- Local Trivy 0.77.0, workflow options (`trivy.yaml`, vuln/misconfig/secret,
  all severities, `ignore-unfixed=false`), cached DB, no policy change:
  636 findings (H130 M224 L282), 0 misconfig, 0 Yarn, 0 Logback, 0 Tika.
- Remaining families only:
  - Shiro 1.13.0 core/web: 564 (6 advisories × 94 POMs). Fixes in 2.1.0–3.0.0;
    3.0.x needs Jakarta servlet, and the previous 3.0.2 attempt broke javax
    filters and `$shiro1$` hash characterization. 2.2.1 attempt also failed.
  - Jetty 9.4.58 http/security/server: 72. Fix 9.4.63 is not on the
    configured Maven Central (run #29); other fixes need Jetty 10/11/12 with a
    newer pax-web/Karaf line.
- No narrow compatible fix exists; no code changed. Next slices: Jakarta +
  Jetty 12 + pax-web/Karaf migration, then Shiro 2/3 with a `$shiro1$`
  hash-compatibility test first. Merge remains blocked.

## Shiro 2.2.1 migration and current scan (2026-12-22)

- Started from the existing `$shiro1$` password tests. With Shiro 2.2.1 forced,
  they first failed on the removed `DefaultHashService` setters and the
  excluded `shiro-crypto-hash` module. Removed the obsolete wildcard Shiro
  module exclusion and moved hash configuration to the 2.2 request API.
- Added a `NexusPasswordService` request override to keep 1,024 SHA-512
  iterations and `Shiro1CryptFormat`; the hash tests verify both the stored
  format and round-trip. Replaced old SHA-1/MD5 services with `SimpleHash`
  comparisons and moved the removed Shiro classes to their 2.x equivalents.
- The full security module passed: 372 tests, 0 failures, 1 skipped. After
  adding the encrypted-format test, the crypto/security reactor passed 373
  tests, 0 failures, 1 skipped. `clean install -Dpublic -DskipTests` passed
  the 118-module reactor with Shiro 2.2.1.
- Trivy 0.77.0 then found Shiro's transitive `bcprov-jdk18on` still at 1.84
  in the assembled feature despite the older Bouncy Castle family being pinned
  at 1.87. Added root dependency management for `bcprov-jdk18on`; the feature
  dependency tree now resolves 1.87. Local vuln scan fell 636 → 542 → 354.
- Remaining vulnerability findings: Shiro 2.2.1 (282 across `shiro-core`,
  `shiro-guice`: CVE-2026-56130 in core/web and CVE-2026-56091 in guice,
  with Trivy listing 3.0.0 as the fix) and Jetty 9.4.58 (72). Shiro 3.0.2
  still requires the Jakarta migration; Jetty needs a supported Pax Web line.
  Full local Trivy policy scan: 354 vulnerabilities, 0 misconfigurations,
  0 secrets. The scan gate remains red.
- GitHub run #35 is for the earlier `dca7f5b7d5` head: build passed and Trivy
  failed. These Shiro/Bouncy Castle changes are uncommitted and not on GitHub
  yet; rerun CI after pushing them.

## Jakarta platform migration evaluation (2026-12-22)

- Target versions exist on Maven Central: Karaf 4.5.0, Pax Web 11.1.4,
  Shiro 3.0.2, guice-servlet 7.0.0. JDK 21 is at
  `~/.sdkman/candidates/java/21.0.8-tem`.
- Lingote does not use Pax Web for HTTP. It embeds Jetty 9.4.58 directly
  (`assemblies/lingote-startup-feature`, `buildsupport/jetty`), with
  `javax.servlet-api` 3.1.0.
- Runtime blocker for the uncommitted Shiro 2.2.1 slice: the Jetty 9.4.58
  server/servlet/security/webapp bundles import `javax.servlet` `[3.1.0,4)`,
  while `shiro-web` 2.2.1 imports `[4.0,5)`. Supplying servlet API 4 would
  leave Jetty unresolved, so this slice cannot start in OSGi and must not
  merge as-is.
- Shiro modules import each other at `[2,3)`, so you can't put core on 3.x
  and leave web/guice on 2.x.
- Shiro 3.0.2: `shiro-web` imports `jakarta.servlet` `[6.1,7)`; `shiro-guice`
  imports Guice `[7,8)` and `jakarta.inject` `[2,3)`. Guice 7 drops
  `javax.inject`, which 1,217 source files use. The web layer adds 210
  `javax.ws.rs` files (RESTEasy 3), 103 `javax.servlet` files, 25 guice-servlet
  files and 15 files using the Jetty API.
- Conclusion: Shiro 3 / Jetty 12 requires a coordinated `javax` → `jakarta`
  migration across injection, servlet and JAX-RS, plus replacement of the
  embedded Jetty stack. The user has explicitly authorized dependency
  remediation before merge, so this migration is in scope and underway.
  Keep PR #2 blocked until runtime, Trivy and CI gates are green.

## Jakarta migration blocker: Eclipse Sisu (2026-12-22)

> Superseded for Shiro: relocating Shiro 3's `jakarta.*` references to
> `javax.*` at build time avoids Guice 7 and a Sisu fork. See the last section.

- Lingote's component model depends on Eclipse Sisu: 96 source files import
  `org.eclipse.sisu`, and 1,304 Java/Groovy files use `javax.inject`. The
  managed version is `0.9.0.M3` (`buildsupport/guice/pom.xml`).
- Maven Central metadata (fetched via curl): the newest Sisu is 1.1.2 and
  the newest Guice is 7.0.0.
- Inspected Sisu 1.1.2:
  - Its manifest imports `javax.inject`, and its bytecode contains no
    `jakarta/inject` reference.
  - `javap` on `org.eclipse.sisu.space.QualifiedTypeVisitor` shows it scans
    only `javax/inject/Qualifier`.
  - Its own POM runs compatibility tests only up to Guice 6.
  - Sisu 0.9.0.M3 imports `javax.inject` too and has no jakarta classes.
- Effect: `shiro-guice` 3.0.x needs Guice `[7,8)` and `jakarta.inject`.
  Guice 7 drops `javax.inject`, and no released Sisu can index or inject
  `jakarta.inject` components. guice-servlet 7, needed for
  `jakarta.servlet`, also needs Guice 7. The migration cannot proceed
  without one of these:
  1. A Sisu release that supports jakarta.inject and Guice 7. None exists.
  2. Forking Sisu or replacing its index, locator and lifecycle.
  3. Replacing `shiro-guice` (2 files: `NexusBundleModule`,
     `WebSecurityModule`) and guice-servlet (25 files) with local code on
     Guice 6. Shiro 3 web would still need `jakarta.servlet` 6.1, which
     means Jetty 12 ee10 and migrating 103 servlet files and 210 JAX-RS files
     (RESTEasy 3 → 6/7).
- Neither path was implemented in this session. No source changed for the
  migration, and no RED/GREEN cycle ran because none was started.
- The uncommitted Shiro 2.2.1 slice still has the known OSGi conflict.
  Jetty 9.4.58 imports `javax.servlet` `[3.1,4)` and `shiro-web` 2.2.1
  imports `[4,5)`. Packaged startup smoke was not re-run this session.
  Merge stays blocked.

## Jetty 12 runtime and registry contract (2026-12-22)

- Continued the already authorized security migration with embedded Jetty 12
  EE8 while keeping the `javax.servlet` application surface. Updated the
  Shiro web integration, Jetty instrumentation, logging adapter, and feature
  wiring. Replaced ExtDirect's two `commons-lang:2.6` calls with local
  compatibility helpers backed by Commons Text/JDK to remove CVE-2025-48924.
- Fixed assembly-time OSGi gaps surfaced by real container boots: register the
  `bundle:` URL resource provider, add resolved Jackson/SnakeYAML/Joda-Time and
  Prometheus metric bundles, align SPI Fly and ASM for Java 17, and make the
  optional Papertrail profiler import explicit.
- `./mvnw --batch-mode --no-transfer-progress install -Dpublic -DskipTests
  -pl assemblies/lingote-base-template -am`: BUILD SUCCESS, 89 modules.
- Built `lingote-nexus-oss:runtime-test` from that assembly. It booted and
  served `/service/rest/v1/status` with HTTP 200. Ran
  `tests/docker_registry_runtime_test.py`: 2 tests passed, covering anonymous
  `/v2/` denial, Basic auth, project-scoped Docker login/push/pull, denial of
  cross-project push, Nexus image search, manifest digest, digest pull and
  delete. The test pulled and used `busybox:1.36` through the local Docker
  daemon.
- **Corrected on review:** this section first claimed that the complete local
  Trivy scan had 0 findings. It did not: at `901e46779a` the same policy exits 1
  with 282 findings, and GitHub scan #38 failed. See the next section.
- PR #2 remains open. The run-time test shows the Lingote side is operational
  locally; cloud publication, cluster rollout, DNS, and the Forja end-to-end
  test remain outstanding.

## PR #2 review: Shiro 3, Jetty 12 regressions, registry isolation (2026-12-22)

Reviewed from `901e46779a`. Nothing is committed or pushed. Scanner policy,
thresholds and ignores are unchanged.

### State found at the PR head

- GitHub: Build and test #38 passed; Vulnerability scan #38 failed in Trivy.
- Local Trivy 0.77.0, same policy: exit 1, 282 findings, all Shiro 2.2.1
  (94 HIGH CVE-2026-56091 in `shiro-guice`; 188 LOW CVE-2026-56130 in
  `shiro-core` and `shiro-web`). Fixed upstream in 3.0.0.
- The Jetty 12 image, compared with the earlier Jetty 9 image, had regressed in
  ways the two runtime tests did not cover (table below).

### Defects fixed, each seen failing first (the advisories in Trivy, the rest in tests)

| Defect | Fix |
| --- | --- |
| Shiro 2.2.1 advisories | Shiro 3.0.2. New `thirdparty-bundles/shiro` relocates `jakarta.servlet`/`jakarta.inject` to `javax.*` for the web and Guice modules. |
| Shiro 3 proxies every method of a guarded class. Plugins that do not import a type used by an inherited method got `NoClassDefFoundError`; `GET /v1/repositories/docker/hosted/{name}` returned 500 and `registry-bootstrap` failed. | `SecurityAopModule` in `lingote-extender` proxies only methods a guard can apply to and resolves annotations on the real class. Type-level and interface-level guards keep full proxying. |
| With anonymous access enabled, a registry with `forceBasicAuth=true` served anonymous requests (Jetty 9 image too). | `DockerSecurityFacet` rejects anonymous unless `forceBasicAuth` is explicitly false. |
| An upload session ID was valid for any image name in the repository. | `DockerUploads.forImage` stores sessions per image name. |
| Jetty 12 answered 400 for `%2F`, `%25` and `//` in paths. | `uriCompliance` in `jetty.xml` allows those three. `%2e%2e` and `%5C` still get 400; Jetty 9 accepted both. |
| Logback 1.5 lost the MDC: user always `*SYSTEM`, all task logs in `unknown.log`. | `PaxLogbackContext` installs an SLF4J-backed MDC adapter. |
| `request.log` had no line breaks. | `AccessPatternLayout` appends one. |
| `JettyServer` registered the `bundle:` resource factory statically, so tests depended on order. | Registered in the constructor. |

### Verification

- Trivy, same policy, after the fixes: exit 0, 0 vulnerabilities,
  misconfigurations and secrets in 122 targets.
- The embedded `shiro-web` and `shiro-guice` stay visible to that scan. They
  were first declared optional, which Trivy skips; a contract test now prevents
  that. The image scan also lists both at 3.0.2 without findings.
- Workflow image smoke on a fresh container: UID 200, `registry-bootstrap` exits
  0 twice in a row, `tests/docker_registry_runtime_test.py` 5/5 (real Docker
  login, push, search, pull and delete, plus the three new tests).
- GET on every REST path in the Swagger document, as admin and anonymously:
  same findings as the PR-head image. `/beta/system/information` returns 500 on
  both, so it predates this work.
- Repository configuration and content survive a container restart.
- Python contract tests: 46 run, 5 skipped (the runtime tests, run separately).
- CI build command, `./mvnw clean install -Dpublic`: BUILD SUCCESS in 25:25,
  5,730 Java tests, 0 failures, 68 skipped. The Shiro bundle's optional flags
  and managed exclusions changed after that build started. The assembly was then
  rebuilt with the final POMs (same file list), the image smoke repeated (5/5),
  and lingote-security (373, 1 skipped), lingote-extender (86) and
  lingote-pax-logging (19) rerun without failures.

### Limits

- **The image itself is not clean.** The workflow scans the source tree. A
  separate `trivy image` run found 77 findings: 8 HIGH, 14 MEDIUM and 1 LOW in
  jars, 49 MEDIUM and 5 LOW in Ubuntu packages. HIGH: Elasticsearch 2.4.3
  (CVE-2019-7611, CVE-2023-31418), jline 3.21.0 from Karaf (CVE-2026-77422,
  -77423, -56740, -56741), and commons-io 2.11.0 (CVE-2024-47554) and
  plexus-utils 3.3.1 (CVE-2025-67030) inside pax-url-aether 2.6.14.
  Reachability was not assessed. Not fixed and not suppressed.
- **The CI gate cannot see Elasticsearch.** `thirdparty-bundles/elasticsearch`
  declares it optional and Trivy skips optional dependencies. This predates the
  PR. Removing the flag would turn the gate red until Elasticsearch 2.4.3 is
  upgraded or removed, so it needs an explicit decision.
- Abandoned upload sessions are not cleaned up.
- An upload in progress during the upgrade must restart, because the session
  path changed.
- GitHub Trivy and build must run again after a push. ECR publication, cluster
  rollout, DNS and the Forja end-to-end test were not exercised.

## PR #3 large-layer commit and refreshed Trivy findings (2026-12-24)

- Nexus logs for the 16.65 GB blob showed an initial `HttpEofException: Early EOF` and a successful retry after about 785 seconds. Docker timed out waiting for response headers. A later push succeeded because Nexus had already stored the blob.
- PR #3 calculates SHA-1 and SHA-256 while upload chunks arrive and passes those hashes and the size into hard-link blob ingestion. Repeated finish requests return the same metadata. Restarted-upload cancellation deletes the temp file without rehashing it.
- `plugins/lingote-repository-docker` tests passed with 34 tests. `git diff --check` passed.
- GitHub run #42 is for code-only commit `c393714a4f3e500365b83aeccb266d626195cdda`, not the dependency changes below. Build and test passed. Vulnerability scan failed with six new database advisories.
- Reproduced the same six findings locally with Trivy 0.77.0 and the repository workflow options. Updated root Yarn resolutions to SVGO 4.1.0, css-select 7.0.0 and postcss-selector-parser 6.1.6. The new lockfile selects domutils 4.1.2. The same local scan now reports zero vulnerabilities, misconfigurations and secrets.
- Yarn immutable install and CoreUI production build passed. The full CoreUI Jest suite was attempted from this nested worktree and failed with duplicate React hook errors because a shared-component path resolved to the parent checkout. This result does not validate the dependency change. A fresh GitHub run after pushing is still required.
- PR #3 merged as `044ab4c56f6fa78b40b24d9b59ee85b246534e07`. Post-merge Build and test #44, Vulnerability scan #44, and Container image #2 all passed. ECR published `main-2-044ab4c56f6fa78b40b24d9b59ee85b246534e07`.
- Flux image automation advanced the image policy and applied the new image in the `lingote` namespace on `urupema-data01`. Deployment is 1/1 ready, the pod is 2/2 running, and public `GET https://registry.institutourupema.com.br/v2/` returned 401 with the Basic challenge.
- A fresh 16.65 GB blob transfer after rollout was not repeated because the existing image layer is already present and content-addressed. Product image-layer CVE review, Forja end-to-end consumer verification, and blob garbage collection remain separate work.

## Registry blob digest mismatch follow-up (2026-12-25)

- The failed Docker upload returned `provided digest did not match uploaded content` for a 44.97 GB layer. Production Nexus logs for its final PUT show `Idle timeout expired: 30000/30000 ms`. The registry's finish handler deletes the temporary upload session on failure, so that failed layer is not recoverable from the upload session. Previously accepted content-addressed layers can still be reused by a retry.
- Changed `DockerUploads.finish` to hash the completed temporary file on disk and use those computed SHA-1/SHA-256 values and byte count for blob ingestion. The registry now logs digest-validation failures separately from blob-store rejections, including expected/calculated digest and byte size for diagnosis. The Docker Jetty connector now gets a dedicated 30-minute idle timeout for blob finalization, while the regular Nexus connector keeps its 30-second default.
- Added tests for multi-chunk 12 MiB content, disk content changed after upload, and the connector-specific timeout contract. `./mvnw --batch-mode --no-transfer-progress -o -Dpublic -pl plugins/lingote-repository-docker test` passed (36 tests).
- Production Kubernetes API could not be reached from this shell because the local SSM tunnel is not running. No production state was changed and no Docker push was retried. The code needs CI, merge, and image rollout before retrying the failed layer.

## Handoff — npm hosted repository slice (2026-12-26)

- Added the first original `npm` repository module for Lingote 3.76.1-01. It includes hosted recipe/API wiring, content/browse storage bindings and streamed extraction of publish attachments. The request body is parsed as JSON without keeping the base64 archive in heap, attachment lengths are checked, and attachments are stored at npm's package `/-/` paths. Scoped packages are covered.
- RED evidence came from `npm publish` succeeding while `npm install` with an independent cache failed because the registry returned 404 for the package tarball. Runtime tests were then added for metadata and scoped attachment PUT/GET. They passed on the local image.
- Runtime verification: local Lingote starts healthy, npm hosted creation returns 201, two npm runtime tests pass, and npm 11 scoped publish, pack and install using a separate cache succeeded. Python contract suite passed 53 tests with 8 skipped. Module Maven compile/install passed.
- The first full assembly exposed missing npm store and browse bindings. Adding `NpmStoreModule` and `NpmBrowseModule` corrected startup. A full assembly with those bindings passed. Subsequent handler changes were compiled and inserted into the local smoke image by replacing the module bundle inside the assembly ZIP. Rerun a clean full assembly after the final handler changes.
- Completed since this handoff: npm proxy/group recipes and REST APIs, local proxy/group creation and public `npm view` smoke checks. PyPI hosted/proxy/group and full Forja credential issuance against the runtime are still outstanding, along with GitHub PR/CI/merge and deployment.
- Local work is uncommitted on `feat/package-repositories`. No production registry state was changed.
