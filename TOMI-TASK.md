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
