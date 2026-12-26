# Spring Boot Production-Ready Starter

[![CI](https://github.com/0lucasf/spring-boot-production-ready-starter/actions/workflows/ci.yml/badge.svg)](https://github.com/0lucasf/spring-boot-production-ready-starter/actions/workflows/ci.yml)
[![Java 21](https://img.shields.io/badge/Java-21_LTS-orange)](https://openjdk.org/projects/jdk/21/)
[![Spring Boot](https://img.shields.io/badge/Spring_Boot-4.1.4-brightgreen)](https://spring.io/projects/spring-boot)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-blue)](https://www.postgresql.org/)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)

[Português brasileiro](README.pt-BR.md)

A small, production-minded foundation for Java applications: Spring Boot on
Java 21 LTS, PostgreSQL, Flyway migrations, Docker Compose, and a CI pipeline
that proves the infrastructure defaults with real integration tests — not
mocks.

> **Honest scope.** This is a starter, not a finished product, and it is not
> deployed anywhere. It contains a minimal sample entity and no business
> features, authentication, or API endpoints. "Production-ready" here means
> the infrastructure concerns below are configured, tested, and reproducible
> ("production-minded infrastructure"); your application still needs its own
> domain, security model, observability, and deployment review before it is a
> production system.

## What is included

- **Java 21 LTS + Spring Boot 4.1.4 + Maven Wrapper 3.9.11** with
  `distributionSha256Sum` verification of the Maven distribution.
- **PostgreSQL 16 + Flyway**: schema is owned by migrations
  (`ddl-auto=validate`); Hibernate never creates tables.
- **HikariCP pool** with environment-tunable size and timeouts
  (`DB_POOL_MAX`, `DB_CONNECTION_TIMEOUT_MS`, …) and coherent defaults.
- **No hardcoded credentials**: database settings come from `DB_URL`,
  `DB_USERNAME`, and a mandatory `DB_PASSWORD` with no default; blank
  passwords and incoherent pool/timeout settings fail fast at startup.
- **Health probes**: Actuator `liveness` (process) and `readiness`
  (process + database) endpoints; only `health` is exposed, with no
  details or components, so internals do not leak.
- **Graceful shutdown + structured logs**: in-flight requests finish on
  SIGTERM; console logs are ECS JSON for aggregators.
- **SBOM + dependency automation**: CycloneDX SBOM on every package,
  Trivy-scanned in CI (transitive and dev/test scopes included);
  Dependabot proposes Maven/Docker/Actions updates weekly, each needing
  review and green CI.
- **Docker**: multi-stage build, Alpine JRE runtime, non-root user
  (`nobody`), images pinned by digest; Compose with a database healthcheck
  and loopback-only published ports.
- **Isolated dev/test databases**: development and integration tests use
  different Compose files, database names, ports, and volumes (table
  below), so test cleanup can never delete development data.
- **GitHub Actions** (actions pinned by SHA, least-privilege permissions):
  1. integration tests against **real PostgreSQL over TCP**;
  2. Docker image build + Compose stack: readiness must return HTTP 200
     `UP` (404/500/503 fail), database outage/recovery without restart,
     structured logs, and clean graceful-shutdown exit;
  3. crash recovery: PostgreSQL is `SIGKILL`ed on a disposable test volume
     (`compose.test.yaml`) and the suite must pass again against the
     recovered database;
  4. Trivy audit of the image (HIGH/CRITICAL fail the job) plus secret and
     misconfiguration scanning of the repository.
- **Surefire memory limits** (`-Xmx512m`, metaspace cap) so test runs stay
  predictable on small machines and CI runners.

## Architecture

```mermaid
flowchart LR
    subgraph CI["GitHub Actions (pinned by SHA)"]
        T["Integration tests<br/>PostgreSQL via TCP"]
        D["Docker / Compose"]
        C["Crash recovery<br/>SIGKILL + restart"]
        S["Trivy audit<br/>HIGH/CRITICAL fail"]
    end
    subgraph App["Spring Boot 4.1.4 · Java 21"]
        JPA["Spring Data JPA<br/>HikariCP pool"]
        FLY["Flyway migrations<br/>ddl-auto=validate"]
        ACT["Actuator probes<br/>liveness / readiness"]
    end
    DB[("PostgreSQL 16<br/>digest-pinned image")]
    App -->|JDBC, env credentials| DB
    FLY -->|owns schema| DB
    CI -.->|proves| App
    CI -.->|proves| DB
```

## Development vs. test database (isolation)

| | Development (`compose.yaml`) | Integration tests (`compose.test.yaml`) |
|---|---|---|
| Compose project | directory name | `starter-test` |
| Database | `starter` (or `$DB_NAME`) | `starter_test` (fixed) |
| Host port | `127.0.0.1:54329` | `127.0.0.1:54330` |
| Volume | `starter-db` | `starter-test-db` |
| App port | `127.0.0.1:8080` | — (tests run on the host) |

Because the stacks share nothing, tearing the tests down with
`docker compose -f compose.test.yaml down -v` can never delete development
data. The reverse is **not** true: a plain `docker compose down -v` targets
the development stack and deletes the `starter-db` volume with all its data —
never use it as test cleanup, and only run it when you really want to discard
the development database. To stop development while keeping the data, use
`docker compose down` (no `-v`).

As a second guard, the `pgtest` profile refuses to start against a database
whose name does not contain `test`, so the integration suite cannot be
pointed at the development database by mistake.

## Quick start

Requirements: Git and JDK 21 for the test suite, or Docker with the Compose
v2 plugin for the full stack. Ports `8080`, `54329`, and `54330` must be free
on `127.0.0.1`.

```bash
git clone https://github.com/0lucasf/spring-boot-production-ready-starter.git
cd spring-boot-production-ready-starter

# Fast tests (H2 in PostgreSQL compatibility mode, no Docker needed)
./mvnw test

# Full development stack with Docker Compose (password is mandatory, no default)
export DB_PASSWORD='choose-a-strong-local-password'
docker compose up --build
# readiness: curl http://127.0.0.1:8080/actuator/health/readiness
# stop keeping the data: docker compose down        (never down -v by habit)
```

Integration tests against real PostgreSQL, on the isolated test stack
(works even while the development stack is running — different port):

```bash
export DB_PASSWORD='choose-a-strong-local-password'
docker compose -f compose.test.yaml up -d --wait db
DB_URL=jdbc:postgresql://127.0.0.1:54330/starter_test DB_USERNAME=app \
  ./mvnw -Dspring.profiles.active=pgtest test
# disposable cleanup — only the test volume is removed:
docker compose -f compose.test.yaml down -v
```

Helper scripts: `scripts/setup.sh` checks the toolchain;
`scripts/recover.sh` rebuilds from a clean state and re-runs the test suite.

> **Clean-environment validation.** The commands above are exercised on every
> push by CI (fresh runner: checkout, JDK 21, real PostgreSQL over TCP,
> Docker/Compose stack, crash recovery, Trivy) — see the CI badge. Locally,
> the H2 suite and the `pgtest` suite against a local PostgreSQL 16 are the
> same commands; Docker itself is only proven in CI, not on every developer
> machine.

## Configuration

| Variable | Default | Purpose |
|---|---|---|
| `DB_URL` | `jdbc:postgresql://127.0.0.1:54329/starter` | JDBC URL |
| `DB_USERNAME` | `app` | Database user |
| `DB_PASSWORD` | — (required) | Database password, no default |
| `DB_NAME` | `starter` | Development database name (Compose only) |
| `DB_POOL_MAX` | `10` | HikariCP maximum pool size |
| `DB_POOL_MIN_IDLE` | `2` | HikariCP minimum idle connections |
| `DB_CONNECTION_TIMEOUT_MS` | `10000` | Wait for a pooled connection |
| `DB_VALIDATION_TIMEOUT_MS` | `5000` | Connection validation timeout |
| `DB_IDLE_TIMEOUT_MS` | `600000` | Idle connection lifetime |
| `DB_MAX_LIFETIME_MS` | `1800000` | Maximum connection lifetime |
| `DB_KEEPALIVE_MS` | `300000` | HikariCP keepalive interval |
| `DB_LEAK_DETECTION_MS` | `60000` | Connection leak detection threshold |
| `SHUTDOWN_TIMEOUT` | `30s` | Graceful shutdown phase timeout |

See `.env.example`. Never commit a real `.env`.

## Tests

25 tests cover health probes and hidden actuator endpoints, negative
configuration (blank password, incoherent pool, non-test database),
production configuration validated directly, plus connection and persistence,
update and delete, commit and rollback, a mid-transaction failure leaving no
partial data, SQL errors not poisoning the pool, concurrent inserts,
optimistic locking (including 16 threads updating the same row — exactly one
wins), pool exhaustion timing out instead of hanging, and Flyway migration
state. They run on H2 for speed and, in CI, against real PostgreSQL over TCP;
the crash-recovery job additionally kills PostgreSQL abruptly and re-runs the
suite.

Critical tests were repeated 50 times locally against real PostgreSQL during
development with zero failures, and the full suite is re-run on every push by
CI (4 jobs: PostgreSQL TCP, Docker/Compose, crash recovery, Trivy).

![Real pgtest run: 25 tests, BUILD SUCCESS](docs/test-evidence.png)

*Actual suite output against real PostgreSQL (rendered from the run log; CI re-runs it over TCP on every push).*

## Security

See [SECURITY.md](SECURITY.md). Highlights: no default or blank password,
health-only actuator exposure, non-root container, digest-pinned images,
SHA-pinned actions, least-privilege CI permissions, SBOM generation, and
Trivy gating on HIGH/CRITICAL findings.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md). Changes are tracked in
[CHANGELOG.md](CHANGELOG.md).

## License

[MIT](LICENSE) © Lucas França
