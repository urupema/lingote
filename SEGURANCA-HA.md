# Segurança e alta disponibilidade

## Estado da base e vulnerabilidades

Este fork está baseado no Nexus Repository `3.76.1-01`, publicado em 23 de
janeiro de 2025. A Sonatype marcou a linha 3.76 como encerrada, com fim de
suporte em 7 de janeiro de 2026 e sunset em 7 de julho de 2026. O repositório
`nexus-public` informa que o código OSS Core não receberá novas atualizações;
a edição Community atual segue outro canal de distribuição.

Na consulta de 21 de dezembro de 2026, o `pom.xml` de `nexus-public` em `main`
declara `3.89.0-09`; as notas do produto já listam Community Edition `3.98.6`.
Esses números descrevem canais de código diferentes e não tornam este fork
equivalente a uma atualização para `3.98.6`.

Isso significa que não é seguro declarar todas as CVEs corrigidas apenas por
atualizar bibliotecas. A verificação de dependências não encontra todas as
falhas no código do produto e este fork ainda requer avaliação e backports
contra advisories do Nexus. Por exemplo, o advisory CVE-2026-3438 abrange
versões Nexus de 3.0.0 a 3.90.2, portanto inclui a base deste fork. O scanner
de CI abaixo falha para vulnerabilidades conhecidas em dependências e também
reporta configurações e segredos detectáveis; ele não substitui revisão de
advisories nem prova ausência de vulnerabilidades. O inventário de patches,
caminhos OSS ausentes e CVEs pendentes está em [CVE-STATUS.md](CVE-STATUS.md).

O `pom.xml` foi ajustado para executar a versão Yarn 3.2.3 declarada em
`package.json` por Corepack. Antes, o POM instalava Yarn 1.22.19, incompatível
com os workspaces `workspace:*` do lockfile e sujeito a CVE-2025-9308.

## Workflows

- `.github/workflows/build-test.yml` roda os testes de contrato e o build/teste
  Maven do reator com Java 17 em push, pull request e execução manual.
- `.github/workflows/security-scan.yml` usa Trivy para dependências, segredos e
  configuração em push, pull request, agenda semanal e execução manual. Achados
  de qualquer severidade tornam a execução vermelha. O SARIF é enviado ao
  GitHub Code Scanning quando o evento permite gravação de alertas.

## Kubernetes e HA

O padrão do Harbor não pode ser copiado como simples aumento de réplicas. O
Harbor separa componentes stateless e depende de PostgreSQL, Redis e storage
compartilhados e altamente disponíveis. Neste código do Nexus OSS, a
configuração `nexus.clustered` é explicitamente recusada como HA-C legado e
não suportado. As APIs e o estado local não foram convertidos para uma
arquitetura multi-writer.

Com datastore PostgreSQL, cada store mantém um advisory lock de sessão em
conexão dedicada: uma segunda instância apontando para o mesmo banco/schema
falha na fase STORAGE com `DataStoreInUseException`, antes dos serviços que
gravam estado. A propriedade `lingote.datastore.instanceLock.waitSeconds`
permite uma espera passiva limitada (padrão `0`, fail-fast); o standby bloqueia
na fase STORAGE e não recebe tráfego antes de adquirir o lock. Se a sessão do
lock cair, a instância fecha o pool e pede shutdown com código diferente de
zero para sair de serviço. O checker roda a cada 5s e limita a consulta de
validação; não há fencing token por transação. O tempo até o PostgreSQL detectar
uma partição depende dos TCP keepalives configurados no servidor. Esta proteção
não coordena o blobstore compartilhado e não habilita active/active.

Por isso, este fork ainda **não oferece HA ativa/ativa em Kubernetes**. Não
execute múltiplas réplicas do Lingote apontando para o mesmo banco ou blobstore;
isso não é uma topologia validada e pode comprometer dados. Uma implantação
Kubernetes segura precisa manter uma única instância ativa, armazenamento
persistente e backup/restore testados, com probes e reinício gerenciados pelo
Kubernetes. Isso melhora recuperação de processo/nó, mas não equivale a HA
ativa/ativa nem elimina indisponibilidade durante failover.

Implementar HA real exige primeiro uma decisão arquitetural sobre banco
externo, coordenação/leases, estado de tarefas e locks distribuídos, cache,
blobstore e compatibilidade de todos os formatos. O código atual contém suporte
de cluster legado e verificações de formato, mas não fornece evidência de que
uma nova implementação multi-writer seja segura. Código nativo C não resolve
esses contratos de consistência e não foi introduzido.

## Fontes consultadas

- [Nexus Repository 3.76.0–3.76.1 release notes](https://help.sonatype.com/en/sonatype-nexus-repository-3-76-0-release-notes.html)
- [Nexus Repository version status](https://help.sonatype.com/en/sonatype-nexus-repository-3-versions-status.html)
- [Nexus Repository Core upstream](https://github.com/sonatype/nexus-public)
- [CVE-2026-3438: Sonatype advisory e versão corrigida](https://support.sonatype.com/hc/en-us/articles/50609137161363-CVE-2026-3438-Nexus-Repository-3-Reflected-Cross-Site-Scripting-XSS-2026-04-08)
- [Nexus Repository 3.98.0–3.98.6 release notes](https://help.sonatype.com/en/sonatype-nexus-repository-3-98-0-release-notes.html)
- [Harbor HA via Helm](https://goharbor.io/docs/2.14.0/install-config/harbor-ha-helm/)
- [frontend-maven-plugin: Corepack](https://github.com/eirslett/frontend-maven-plugin#installing-node-and-corepack)
