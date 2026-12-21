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

`./mvnw -Dpublic -DskipTests compile` parou em `lingote-ui-plugin`. O plugin
Maven usa Yarn 1.22.19 e os pacotes têm dependências `workspace:*`, que o Yarn 1
tentou buscar no registry. Essa versão do Yarn e o protocolo `workspace:*` já
constavam no estado anterior à renomeação. A compilação Java completa e a suíte
de testes permanecem sem validação. O override `-Dyarn.version=v3.2.3` também
falhou com HTTP 404 no `frontend-maven-plugin` 1.11.3. Já o comando
`./mvnw -Dpublic -DskipTests -pl components/lingote-pax-exam -am compile`
passou.

Os nomes npm `@sonatype/*` e os caminhos sob `private/` mencionados por dois
scripts foram preservados. Os caminhos `private/` não existem neste export OSS.
As licenças e os avisos de copyright existentes foram preservados; ver
`MUDANCAS.md`. Consumidores externos das coordenadas Maven podem precisar
atualizar `artifactId`s.
