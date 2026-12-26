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

- **Java 21 LTS + Spring Boot 4.1.4 + Maven Wrapper 3.9.11** com verificação
  `distributionSha256Sum` da distribuição do Maven.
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

```mermaid
flowchart LR
    subgraph CI["GitHub Actions (fixado por SHA)"]
        T["Testes de integração<br/>PostgreSQL via TCP"]
        D["Docker / Compose"]
        C["Recuperação de crash<br/>SIGKILL + restart"]
        S["Auditoria Trivy<br/>HIGH/CRITICAL reprova"]
    end
    subgraph App["Spring Boot 4.1.4 · Java 21"]
        JPA["Spring Data JPA<br/>pool HikariCP"]
        FLY["Migrações Flyway<br/>ddl-auto=validate"]
        ACT["Probes Actuator<br/>liveness / readiness"]
    end
    DB[("PostgreSQL 16<br/>imagem fixada por digest")]
    App -->|JDBC, credenciais por ambiente| DB
    FLY -->|dono do schema| DB
    CI -.->|prova| App
    CI -.->|prova| DB
```

## Banco de desenvolvimento × banco de teste (isolamento)

| | Desenvolvimento (`compose.yaml`) | Testes de integração (`compose.test.yaml`) |
|---|---|---|
| Projeto Compose | nome da pasta | `starter-test` |
| Banco | `starter` (ou `$DB_NAME`) | `starter_test` (fixo) |
| Porta no host | `127.0.0.1:54329` | `127.0.0.1:54330` |
| Volume | `starter-db` | `starter-test-db` |
| Porta da app | `127.0.0.1:8080` | — (testes rodam no host) |

Como as stacks não compartilham nada, encerrar os testes com
`docker compose -f compose.test.yaml down -v` nunca apaga dados de
desenvolvimento. O contrário **não** é verdade: um `docker compose down -v`
simples mira a stack de desenvolvimento e apaga o volume `starter-db` com
todos os dados — nunca use como limpeza de teste, e só rode quando quiser
mesmo descartar o banco de dev. Para parar o desenvolvimento mantendo os
dados, use `docker compose down` (sem `-v`).

Como segunda trava, o perfil `pgtest` recusa iniciar contra um banco cujo
nome não contenha `test`, então a suíte de integração não pode ser apontada
para o banco de desenvolvimento por engano.

## Começando

Requisitos: Git e JDK 21 para a suíte de testes, ou Docker com o plugin
Compose v2 para a stack completa. As portas `8080`, `54329` e `54330`
precisam estar livres em `127.0.0.1`.

```bash
git clone https://github.com/0lucasf/spring-boot-production-ready-starter.git
cd spring-boot-production-ready-starter

# Testes rápidos (H2 em modo de compatibilidade PostgreSQL, sem Docker)
./mvnw test

# Stack de desenvolvimento completa com Docker Compose (senha obrigatória, sem padrão)
export DB_PASSWORD='escolha-uma-senha-local-forte'
docker compose up --build
# readiness: curl http://127.0.0.1:8080/actuator/health/readiness
# parar mantendo os dados: docker compose down      (nunca down -v por hábito)
```

Testes de integração contra PostgreSQL real, na stack de teste isolada
(funciona mesmo com a stack de dev rodando — porta diferente):

```bash
export DB_PASSWORD='escolha-uma-senha-local-forte'
docker compose -f compose.test.yaml up -d --wait db
DB_URL=jdbc:postgresql://127.0.0.1:54330/starter_test DB_USERNAME=app \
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
| `DB_USERNAME` | `app` | Usuário do banco |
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

25 testes cobrem probes de saúde e endpoints ocultos do actuator,
configuração negativa (senha vazia, pool incoerente, banco não-teste),
configuração de produção validada diretamente, além de conexão e
persistência, atualização e exclusão, commit e rollback, falha no meio da
transação sem dado parcial, erro de SQL sem envenenar o pool, inserções
concorrentes, lock otimista (inclusive 16 threads atualizando o mesmo
registro — exatamente uma vence), timeout de pool esgotado sem travar e
estado das migrações Flyway. Rodam em H2 pela velocidade e, no CI, contra
PostgreSQL real via TCP; o job de recuperação ainda mata o PostgreSQL
abruptamente e roda a suíte de novo.

Os testes críticos foram repetidos 50 vezes localmente contra PostgreSQL
real durante o desenvolvimento, sem falhas, e a suíte completa roda a cada
push no CI (4 jobs: PostgreSQL TCP, Docker/Compose, recuperação de crash,
Trivy).

![Execução real do pgtest: 25 testes, BUILD SUCCESS](docs/test-evidence.png)

*Saída real da suíte contra PostgreSQL de verdade (renderizada do log da execução; o CI roda de novo via TCP a cada push).*

## Segurança

Veja [SECURITY.md](SECURITY.md). Destaques: sem senha padrão nem vazia,
actuator só com health, container sem privilégio, imagens fixadas por
digest, actions fixadas por SHA, permissões mínimas no CI, SBOM e Trivy
reprovando HIGH/CRITICAL.

## Contribuindo

Veja [CONTRIBUTING.md](CONTRIBUTING.md). Mudanças em
[CHANGELOG.md](CHANGELOG.md).

## Licença

[MIT](LICENSE) © Lucas França
