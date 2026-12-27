# Spring Boot Production-Ready Starter

[![CI](https://github.com/0lucasf/spring-boot-production-ready-starter/actions/workflows/ci.yml/badge.svg)](https://github.com/0lucasf/spring-boot-production-ready-starter/actions/workflows/ci.yml)
[![Java 21](https://img.shields.io/badge/Java-21_LTS-orange)](https://openjdk.org/projects/jdk/21/)
[![Spring Boot](https://img.shields.io/badge/Spring_Boot-4.1.4-brightgreen)](https://spring.io/projects/spring-boot)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-blue)](https://www.postgresql.org/)
[![Licença: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)

[English](README.md)

Base pequena e orientada a produção para aplicações Java: Spring Boot em
Java 21 LTS, PostgreSQL, migrações Flyway, Docker Compose e um CI que prova
os padrões de infraestrutura com testes de integração reais — sem mocks.

> **Escopo honesto.** É um starter, não um produto acabado, e não está
> implantado em lugar nenhum. Contém uma entidade de exemplo mínima e
> nenhuma regra de negócio, autenticação ou endpoint de API.
> "Production-ready" aqui significa que os itens de infraestrutura abaixo
> estão configurados, testados e reproduzíveis (infraestrutura preparada
> para produção); sua aplicação ainda precisa do próprio domínio, modelo de
> segurança, observabilidade e revisão de implantação antes de ser um
> sistema de produção.

## O que está incluído

- **Java 21 LTS + Spring Boot 4.1.4 + Maven 3.10.3** (via Maven Wrapper
  3.4.0) com verificação `distributionSha256Sum` da distribuição do Maven.
- **PostgreSQL 16 + Flyway**: o schema pertence às migrações
  (`ddl-auto=validate`); o Hibernate nunca cria tabelas.
- **Pool HikariCP** com tamanho e timeouts ajustáveis por ambiente
  (`DB_POOL_MAX`, `DB_CONNECTION_TIMEOUT_MS`, …) e padrões coerentes.
- **Nenhuma credencial fixa**: configuração por `DB_URL`, `DB_USERNAME` e
  `DB_PASSWORD` obrigatório, sem valor padrão; senha vazia e pool/timeouts
  incoerentes são rejeitados na inicialização.
- **Probes de saúde**: Actuator `liveness` (processo) e `readiness`
  (processo + banco); só `health` é exposto, sem detalhes nem componentes.
- **Encerramento gracioso + logs estruturados**: requisições em andamento
  terminam no SIGTERM; logs do console em JSON ECS.
- **SBOM + automação de dependências**: SBOM CycloneDX a cada package,
  auditado pelo Trivy no CI (inclui transitivas e dev/teste); Dependabot
  propõe atualizações semanais de Maven/Docker/Actions, cada uma exigindo
  revisão e CI verde.
- **Docker**: build multi-stage, runtime Alpine JRE, usuário sem privilégio
  (`nobody`), imagens fixadas por digest; Compose com healthcheck do banco
  e portas publicadas só em loopback.
- **Bancos de dev/teste isolados**: desenvolvimento e testes de integração
  usam arquivos Compose, nomes de banco, portas e volumes diferentes
  (tabela abaixo), então a limpeza dos testes nunca apaga dados de dev.
- **GitHub Actions** (actions fixadas por SHA, permissões mínimas):
  1. testes de integração contra **PostgreSQL real via TCP**;
  2. build Docker + Compose: readiness precisa retornar HTTP 200 `UP`
     (404/500/503 reprovam), queda e volta do banco sem restart, logs
     estruturados e saída limpa no encerramento gracioso;
  3. recuperação de crash: PostgreSQL recebe `SIGKILL` em volume de teste
     descartável (`compose.test.yaml`) e a suíte precisa passar de novo no
     banco recuperado;
  4. auditoria Trivy da imagem (HIGH/CRITICAL reprovam o job) e varredura de
     segredos/má configuração do repositório.
- **Limites de memória do Surefire** (`-Xmx512m`, teto de metaspace) para
  execuções previsíveis em máquinas pequenas e no CI.

## Arquitetura

Diagramas SVG estáticos (tema claro/escuro), separados por assunto para cada visão mostrar só componentes reais. A fonte Mermaid editável está linkada abaixo de cada diagrama.

### Componentes em execução

![Diagrama de arquitetura: configuração por ambiente validada fail-fast, a aplicação Spring Boot com a entidade JPA SampleRecord, pool HikariCP e migrações Flyway, probes de saúde do Actuator como única superfície HTTP, e PostgreSQL 16. Não há API de negócio nem autenticação no starter.](docs/diagrams/architecture.pt-BR.svg)

[Ampliar diagrama](docs/diagrams/architecture.pt-BR.svg) · Fonte editável (Mermaid): [docs/diagrams/architecture.pt-BR.mmd](docs/diagrams/architecture.pt-BR.mmd).

### Docker e PostgreSQL

![Diagrama Docker: build multi-stage do Temurin 21 JDK para JRE Alpine rodando como nobody com healthcheck de readiness; serviço app do Compose em 127.0.0.1:8080 somente leitura e sem capabilities, dependendo de um PostgreSQL 16 fixado por digest e saudável em 127.0.0.1:54329, usuários de banco com privilégio mínimo do script de inicialização e volume de dados externo.](docs/diagrams/docker-postgresql.pt-BR.svg)

[Ampliar diagrama](docs/diagrams/docker-postgresql.pt-BR.svg) · Fonte editável (Mermaid): [docs/diagrams/docker-postgresql.pt-BR.mmd](docs/diagrams/docker-postgresql.pt-BR.mmd).

### Pipeline de CI

![Diagrama de CI: push, pull request ou disparo manual roda quatro jobs em paralelo — testes de integração contra PostgreSQL real via TCP, verificações da stack Docker e Compose, recuperação de crash após SIGKILL do PostgreSQL e auditoria de vulnerabilidades com Trivy — além de atualizações semanais do Dependabot, cada uma exigindo revisão e CI verde.](docs/diagrams/ci-pipeline.pt-BR.svg)

[Ampliar diagrama](docs/diagrams/ci-pipeline.pt-BR.svg) · Fonte editável (Mermaid): [docs/diagrams/ci-pipeline.pt-BR.mmd](docs/diagrams/ci-pipeline.pt-BR.mmd).

## Banco de desenvolvimento × banco de teste (isolamento)

![Diagrama de isolamento comparando as stacks de desenvolvimento e teste: starter-dev com banco starter na porta 54329 e volume externo starter-dev-db contra starter-test com banco starter_test na porta 54330 e volume descartável, além da trava do perfil pgtest no código, que recusa qualquer banco que não seja exatamente o banco de teste da allowlist.](docs/diagrams/dev-test-isolation.pt-BR.svg)

[Ampliar diagrama](docs/diagrams/dev-test-isolation.pt-BR.svg) · Fonte editável (Mermaid): [docs/diagrams/dev-test-isolation.pt-BR.mmd](docs/diagrams/dev-test-isolation.pt-BR.mmd).

| | Desenvolvimento (`compose.yaml`) | Testes de integração (`compose.test.yaml`) |
|---|---|---|
| Projeto Compose | `starter-dev` | `starter-test` |
| Banco | `starter` (ou `$DB_NAME`) | `starter_test` (fixo) |
| Porta no host | `127.0.0.1:54329` | `127.0.0.1:54330` |
| Volume | `starter-dev-db` (**externo**) | `starter-test-db` (descartável) |
| Usuários | `starter_admin` (bootstrap), `app_migrator` (DDL), `app_runtime` (só DML) | `starter_test_app` |
| Credenciais | `DB_ADMIN_PASSWORD`, `MIGRATION_DB_PASSWORD`, `DB_PASSWORD` | `TEST_DB_PASSWORD` (separada) |
| Porta da app | `127.0.0.1:8080` | — (testes rodam no host) |

O volume de desenvolvimento é **externo**, então `docker compose down -v`
(qualquer variante) nunca apaga dados de desenvolvimento — o Compose não
remove volumes externos. Crie uma vez com
`docker volume create starter-dev-db`; apagar dados de dev é um
`docker volume rm starter-dev-db` explícito. Encerrar os testes com
`docker compose -f compose.test.yaml down -v` remove só o volume
descartável de teste.

Defesa em profundidade no código: o perfil `pgtest` recusa iniciar se
**qualquer** condição falhar — opt-in explícito
`STARTER_ALLOW_TEST_DATABASE=true`, nome do banco exatamente na allowlist
(`starter_test` por padrão; nomes reservados como `starter` nunca podem
ser allowlistados), usuário de teste dedicado `starter_test_app` e porta
do host diferente da porta de desenvolvimento 54329. Um banco que apenas
*contém* "test" no nome é rejeitado.

## Começando

Requisitos: Git e JDK 21 para a suíte de testes, ou Docker com o plugin
Compose v2 para a stack completa. As portas `8080`, `54329` e `54330`
precisam estar livres em `127.0.0.1`.

```bash
git clone https://github.com/0lucasf/spring-boot-production-ready-starter.git
cd spring-boot-production-ready-starter

# Testes rápidos (H2 em modo de compatibilidade PostgreSQL, sem Docker)
./mvnw test

# Stack de desenvolvimento completa com Docker Compose. Três senhas
# distintas são obrigatórias (sem padrão): admin, migrator e runtime.
export DB_ADMIN_PASSWORD='escolha-uma-senha-forte-admin'
export MIGRATION_DB_PASSWORD='escolha-uma-senha-forte-migrator'
export DB_PASSWORD='escolha-uma-senha-forte-runtime'
docker volume create starter-dev-db   # uma vez; externo, sobrevive ao down -v
docker compose up --build
# readiness: curl http://127.0.0.1:8080/actuator/health/readiness
# parar: docker compose down            (volume externo é mantido)
```

Testes de integração contra PostgreSQL real, na stack de teste isolada
(funciona mesmo com a stack de dev rodando — porta diferente):

```bash
export TEST_DB_PASSWORD='escolha-uma-senha-descartavel-de-teste'
docker compose -f compose.test.yaml up -d --wait db
STARTER_ALLOW_TEST_DATABASE=true \
DB_URL=jdbc:postgresql://127.0.0.1:54330/starter_test \
DB_USERNAME=starter_test_app DB_PASSWORD="$TEST_DB_PASSWORD" \
  ./mvnw -Dspring.profiles.active=pgtest test
# limpeza descartável — só o volume de teste é removido:
docker compose -f compose.test.yaml down -v
```

Scripts auxiliares: `scripts/setup.sh` confere o toolchain;
`scripts/recover.sh` reconstrói do zero e roda a suíte de novo.

> **Validação em ambiente limpo.** Os comandos acima são exercitados a cada
> push pelo CI (runner novo: checkout, JDK 21, PostgreSQL real via TCP,
> stack Docker/Compose, recuperação de crash, Trivy) — veja o badge de CI.
> Localmente, a suíte H2 e a suíte `pgtest` contra um PostgreSQL 16 local
> são os mesmos comandos; o Docker em si só é provado no CI, não em toda
> máquina de desenvolvedor.

## Configuração

| Variável | Padrão | Finalidade |
|---|---|---|
| `DB_URL` | `jdbc:postgresql://127.0.0.1:54329/starter` | URL JDBC |
| `DB_USERNAME` | `app_runtime` | Usuário runtime (só DML no Compose) |
| `FLYWAY_USERNAME` / `FLYWAY_PASSWORD` | usuário do datasource | Usuário de migração (DDL) separado; `FLYWAY_PASSWORD` passa a ser obrigatória (sem fallback para `DB_PASSWORD`) |
| `DB_ADMIN_PASSWORD` | — (obrigatória, Compose) | Senha do superusuário bootstrap |
| `MIGRATION_DB_PASSWORD` | — (obrigatória, Compose) | Senha do `app_migrator` |
| `TEST_DB_PASSWORD` | — (obrigatória, stack de teste) | Credencial descartável de teste |
| `DB_STATEMENT_TIMEOUT_MS` / `DB_LOCK_TIMEOUT_MS` | `30000` / `5000` | Timeouts de query/lock no servidor (inteiros positivos, validados fail-fast) |
| `DB_PASSWORD` | — (obrigatória) | Senha do banco, sem padrão |
| `DB_NAME` | `starter` | Nome do banco de dev (só no Compose) |
| `DB_POOL_MAX` | `10` | Tamanho máximo do pool HikariCP |
| `DB_POOL_MIN_IDLE` | `2` | Conexões ociosas mínimas |
| `DB_CONNECTION_TIMEOUT_MS` | `10000` | Espera por conexão do pool |
| `DB_VALIDATION_TIMEOUT_MS` | `5000` | Timeout de validação |
| `DB_IDLE_TIMEOUT_MS` | `600000` | Vida de conexão ociosa |
| `DB_MAX_LIFETIME_MS` | `1800000` | Vida máxima da conexão |
| `DB_KEEPALIVE_MS` | `300000` | Intervalo de keepalive do HikariCP |
| `DB_LEAK_DETECTION_MS` | `60000` | Limite de detecção de vazamento de conexão |
| `SHUTDOWN_TIMEOUT` | `30s` | Timeout da fase de encerramento gracioso |

Veja `.env.example`. Nunca commite um `.env` real.

## Testes

39 testes cobrem probes de saúde e endpoints ocultos do actuator,
configuração negativa (senha vazia, pool incoerente, banco não-teste),
configuração de produção validada diretamente, encerramento gracioso com
requisição realmente em andamento (medido), visibilidade read-committed e
rollback atômico de lote, além de conexão e
persistência, atualização e exclusão, commit e rollback, falha no meio da
transação sem dado parcial, erro de SQL sem envenenar o pool, inserções
concorrentes, lock otimista (inclusive 16 threads atualizando o mesmo
registro — exatamente uma vence), timeout de pool esgotado sem travar e
estado das migrações Flyway. Rodam em H2 pela velocidade e, no CI, contra
PostgreSQL real via TCP; o job de recuperação ainda mata o PostgreSQL
abruptamente e roda a suíte de novo. Um teste é opt-in por ambiente
(`FlywayHistoryPrivilegeTests`, reportado como skipped sem ele): contra um
PostgreSQL com papéis separados, prova que o `app_runtime` não consegue
select, insert, update, delete nem truncate em `flyway_schema_history`,
mantendo o DML nas tabelas da aplicação, inclusive nas criadas depois das
migrações. O CI o roda contra a stack do Compose.

Os testes críticos foram repetidos 50 vezes localmente contra PostgreSQL
real durante o desenvolvimento, sem falhas, e a suíte completa roda a cada
push no CI (4 jobs: PostgreSQL TCP, Docker/Compose, recuperação de crash,
Trivy).

![Execução real do pgtest: BUILD SUCCESS](docs/test-evidence.png)

*Saída real da suíte contra PostgreSQL de verdade (renderizada do log da execução; o CI roda de novo via TCP a cada push).*

Snapshots de evidência versionados e sem login (resumos Surefire,
SBOM, relatório Trivy, SHA-256 do jar reproduzível, recuperação e
encerramento gracioso, com comandos de reprodução) ficam em
[docs/evidence/](docs/evidence/README.md).

## Segurança

Veja [SECURITY.md](SECURITY.md). Destaques: sem senha padrão nem vazia,
usuários de banco com privilégio mínimo (runtime só DML e sem acesso ao
histórico de migrações do Flyway, migrator dono do schema), isolamento de
teste em camadas com volume de dev externo,
actuator só com health, respostas de erro sem vazar mensagens, container
sem privilégio e somente-leitura, imagens fixadas por digest, actions
fixadas por SHA, permissões mínimas no CI, SBOM e Trivy reprovando
HIGH/CRITICAL. Limitações conhecidas (TLS, autenticação, backups, proposta
de proteção de branch) estão documentadas lá — este starter é
infraestrutura production-minded, não um sistema implantado em produção.

> **Volumes existentes.** Os usuários de privilégio mínimo são criados por
> `docker/db-init/` apenas na primeira inicialização de um volume vazio.
> Com um volume de versão anterior, comece do zero (`docker volume rm` no
> volume antigo, perdendo os dados) ou crie `app_migrator`/`app_runtime`
> manualmente com os grants daquele script. A migração `V2` também
> revoga qualquer acesso do runtime ao `flyway_schema_history` na
> próxima inicialização, inclusive em volumes criados antes dela.

## Contribuindo

Veja [CONTRIBUTING.md](CONTRIBUTING.md). Mudanças em
[CHANGELOG.md](CHANGELOG.md).

## Licença

[MIT](LICENSE) © Lucas França
