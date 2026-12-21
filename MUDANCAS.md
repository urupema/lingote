# Registro de mudanças

Este arquivo registra o escopo da renomeação do fork e o que foi aplicado.

## Identidade do fork

- O README apresenta o projeto como Lingote e como fork da edição OSS do
  Sonatype Nexus Repository, baseado na release `3.76.1-01`.
- A branch padrão do repositório é `main`.
- A URL e os metadados SCM do POM raiz apontam para `urupema/lingote`.

## Renomeação aplicada

- Renomeados 88 diretórios de módulos Maven de `nexus-*` para `lingote-*`.
- Renomeados 116 `artifactId`s próprios e atualizadas 861 referências internas
  nos POMs.
- Atualizados os nomes de features e coordenadas Maven internas usadas pelo
  bootstrap OSS, pelos assemblies, pelo `nxrm.groovy` e pelos helpers Pax Exam.
- Preservados os grupos e o grafo dos agregadores `buildsupport`, `assemblies`,
  `components`, `plugins`, `testsuite` e `thirdparty-bundles`.
- Atualizados os três caminhos de workspace JavaScript, o `yarn.lock`, os
  scripts de build e as referências de caminho na documentação e nos
  comentários que apontavam para módulos movidos.
- Mantidos `groupId`s, pacotes Java, APIs, nomes de pacotes npm e nomes dos
  comandos do produto. Os caminhos `private/` citados por dois scripts são do
  export privado upstream e não existem neste checkout OSS.

O contrato estrutural está em `tests/lingote_module_layout_test.py`. Após as
renomeações, os oito testes passam. `./mvnw -Dpublic validate` validou os 117
projetos do reactor; a compilação direcionada de `lingote-pax-exam` e suas
dependências também passou.

## Licença e avisos

A EPL 1.0 não exige este registro; ele mantém o escopo e a origem das mudanças
consultáveis. A licença e os avisos de copyright herdados foram preservados.
Contribuições do fork devem continuar identificáveis, e componentes de
terceiros mantêm suas licenças próprias. A alteração dos `artifactId`s pode
exigir atualização de consumidores externos das coordenadas Maven.

## Validação JavaScript

O `yarn.lock` foi atualizado com Yarn 3.2.3, conforme `package.json`. A
verificação `YARN_ENABLE_SCRIPTS=false npm exec --yes
--package=@yarnpkg/cli-dist@3.2.3 -- yarn install --immutable` passou e manteve
o lockfile consistente sem executar scripts de dependências.

A compilação Maven completa com a configuração do POM parou em
`lingote-ui-plugin`: o plugin invoca Yarn 1.22.19, mas os pacotes usam o
protocolo `workspace:*` do Yarn 3. Tentar sobrescrever a versão com
`-Dyarn.version=v3.2.3` resultou em HTTP 404 no `frontend-maven-plugin` 1.11.3.
A configuração Yarn 1.22.19 e as dependências `workspace:*` já existiam antes
da renomeação; a validação do lockfile com Yarn 3 passou.
