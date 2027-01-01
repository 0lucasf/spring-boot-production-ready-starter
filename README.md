# Spring Boot Production-Ready Starter

[![CI](https://github.com/0lucasf/spring-boot-production-ready-starter/actions/workflows/ci.yml/badge.svg)](https://github.com/0lucasf/spring-boot-production-ready-starter/actions/workflows/ci.yml)
[![Java 21](https://img.shields.io/badge/Java-21_LTS-orange)](https://openjdk.org/projects/jdk/21/)
[![Spring Boot](https://img.shields.io/badge/Spring_Boot-4.2.1-brightgreen)](https://spring.io/projects/spring-boot)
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

- **Java 21 LTS + Spring Boot 4.2.1 + Maven 3.10.3** (via Maven Wrapper
  3.4.0) with `distributionSha256Sum` verification of the Maven distribution.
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

Static SVG diagrams (light/dark aware), split by concern so each view shows only real components. The editable Mermaid source is linked under each diagram.

### Runtime components

![Architecture diagram: environment configuration validated fail-fast, the Spring Boot application with SampleRecord JPA entity, HikariCP pool and Flyway migrations, Actuator health probes as the only HTTP surface, and PostgreSQL 16. There is no business API or authentication in the starter.](docs/diagrams/architecture.svg)

[View full-size diagram](docs/diagrams/architecture.svg) · Editable source (Mermaid): [docs/diagrams/architecture.mmd](docs/diagrams/architecture.mmd).

### Docker and PostgreSQL

![Docker diagram: multi-stage build from Temurin 21 JDK to Alpine JRE running as nobody with a readiness healthcheck; Compose app service on 127.0.0.1:8080 read-only with all capabilities dropped, depending on a healthy digest-pinned PostgreSQL 16 on 127.0.0.1:54329, least-privilege database users from the init script, and an external data volume.](docs/diagrams/docker-postgresql.svg)

[View full-size diagram](docs/diagrams/docker-postgresql.svg) · Editable source (Mermaid): [docs/diagrams/docker-postgresql.mmd](docs/diagrams/docker-postgresql.mmd).

### CI pipeline

![CI diagram: push, pull request or manual dispatch runs four parallel jobs — integration tests against real PostgreSQL over TCP, Docker and Compose stack checks, crash recovery after SIGKILL of PostgreSQL, and Trivy vulnerability audit — plus weekly Dependabot updates that each need review and green CI.](docs/diagrams/ci-pipeline.svg)

[View full-size diagram](docs/diagrams/ci-pipeline.svg) · Editable source (Mermaid): [docs/diagrams/ci-pipeline.mmd](docs/diagrams/ci-pipeline.mmd).

## Development vs. test database (isolation)

![Isolation diagram comparing development and test stacks: starter-dev with database starter on port 54329 and external volume starter-dev-db versus starter-test with database starter_test on port 54330 and disposable volume, plus the pgtest profile guard in code that refuses any database that is not exactly the allowlisted test database.](docs/diagrams/dev-test-isolation.svg)

[View full-size diagram](docs/diagrams/dev-test-isolation.svg) · Editable source (Mermaid): [docs/diagrams/dev-test-isolation.mmd](docs/diagrams/dev-test-isolation.mmd).

| | Development (`compose.yaml`) | Integration tests (`compose.test.yaml`) |
|---|---|---|
| Compose project | `starter-dev` | `starter-test` |
| Database | `starter` (or `$DB_NAME`) | `starter_test` (fixed) |
| Host port | `127.0.0.1:54329` | `127.0.0.1:54330` |
| Volume | `starter-dev-db` (**external**) | `starter-test-db` (disposable) |
| Users | `starter_admin` (bootstrap), `app_migrator` (DDL), `app_runtime` (DML only) | `starter_test_app` |
| Credentials | `DB_ADMIN_PASSWORD`, `MIGRATION_DB_PASSWORD`, `DB_PASSWORD` | `TEST_DB_PASSWORD` (separate) |
| App port | `127.0.0.1:8080` | — (tests run on the host) |

The development volume is **external**, so `docker compose down -v` (any
variant) can never delete development data — Compose does not remove
external volumes. Create it once with `docker volume create starter-dev-db`;
deleting development data is an explicit `docker volume rm starter-dev-db`.
Tearing the tests down with `docker compose -f compose.test.yaml down -v`
removes only the disposable test volume.

Defense in depth in code: the `pgtest` profile refuses to start unless
**all** of these hold — explicit opt-in
`STARTER_ALLOW_TEST_DATABASE=true`, database name exactly on the allowlist
(`starter_test` by default; reserved names such as `starter` can never be
allowlisted), dedicated test user `starter_test_app`, and host port other
than the development port 54329. A database merely *containing* "test" in
its name is rejected.

## Quick start

Requirements: Git and JDK 21 for the test suite, or Docker with the Compose
v2 plugin for the full stack. Ports `8080`, `54329`, and `54330` must be free
on `127.0.0.1`.

```bash
git clone https://github.com/0lucasf/spring-boot-production-ready-starter.git
cd spring-boot-production-ready-starter

# Fast tests (H2 in PostgreSQL compatibility mode, no Docker needed)
./mvnw test

# Full development stack with Docker Compose. Three distinct passwords are
# mandatory (no defaults): bootstrap admin, Flyway migrator, app runtime.
export DB_ADMIN_PASSWORD='choose-a-strong-admin-password'
export MIGRATION_DB_PASSWORD='choose-a-strong-migrator-password'
export DB_PASSWORD='choose-a-strong-runtime-password'
docker volume create starter-dev-db   # once; external, survives down -v
docker compose up --build
# readiness: curl http://127.0.0.1:8080/actuator/health/readiness
# stop: docker compose down             (data volume is external and kept)
```

Integration tests against real PostgreSQL, on the isolated test stack
(works even while the development stack is running — different port):

```bash
export TEST_DB_PASSWORD='choose-a-disposable-test-password'
docker compose -f compose.test.yaml up -d --wait db
STARTER_ALLOW_TEST_DATABASE=true \
DB_URL=jdbc:postgresql://127.0.0.1:54330/starter_test \
DB_USERNAME=starter_test_app DB_PASSWORD="$TEST_DB_PASSWORD" \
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
| `DB_USERNAME` | `app_runtime` | Runtime database user (DML only in Compose) |
| `FLYWAY_USERNAME` / `FLYWAY_PASSWORD` | datasource user | Separate migration (DDL) user; `FLYWAY_PASSWORD` is then required (no fallback to `DB_PASSWORD`) |
| `DB_ADMIN_PASSWORD` | — (required, Compose) | Bootstrap superuser password |
| `MIGRATION_DB_PASSWORD` | — (required, Compose) | `app_migrator` password |
| `TEST_DB_PASSWORD` | — (required, test stack) | Disposable test credential |
| `DB_STATEMENT_TIMEOUT_MS` / `DB_LOCK_TIMEOUT_MS` | `30000` / `5000` | Server-side query/lock timeouts (positive integers, validated fail-fast) |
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

39 tests cover health probes and hidden actuator endpoints, negative
configuration (blank password, incoherent pool, non-test database),
production configuration validated directly, graceful shutdown with a
request genuinely in flight (timed), read-committed visibility and atomic
batch rollback, plus connection and persistence,
update and delete, commit and rollback, a mid-transaction failure leaving no
partial data, SQL errors not poisoning the pool, concurrent inserts,
optimistic locking (including 16 threads updating the same row — exactly one
wins), pool exhaustion timing out instead of hanging, and Flyway migration
state. They run on H2 for speed and, in CI, against real PostgreSQL over TCP;
the crash-recovery job additionally kills PostgreSQL abruptly and re-runs the
suite. One test is opt-in by environment
(`FlywayHistoryPrivilegeTests`, reported as skipped without it): against a
split-role PostgreSQL it proves `app_runtime` cannot select, insert, update,
delete or truncate `flyway_schema_history` while keeping DML on application
tables, including tables created after the migrations. CI runs it against
the Compose stack.

Critical tests were repeated 50 times locally against real PostgreSQL during
development with zero failures, and the full suite is re-run on every push by
CI (4 jobs: PostgreSQL TCP, Docker/Compose, crash recovery, Trivy).

![Real pgtest run: BUILD SUCCESS](docs/test-evidence.png)

*Actual suite output against real PostgreSQL (rendered from the run log; CI re-runs it over TCP on every push).*

Versioned, login-free evidence snapshots (Surefire summaries, SBOM,
Trivy report, reproducible-jar SHA-256, recovery and graceful-shutdown
results, with reproduction commands) live in
[docs/evidence/](docs/evidence/README.md).

## Security

See [SECURITY.md](SECURITY.md). Highlights: no default or blank password,
least-privilege database users (runtime DML only and no access to the
Flyway migration history, migrator owns the schema),
layered test-database isolation with an external development volume,
health-only actuator exposure, error responses without leaked messages,
non-root read-only container, digest-pinned images, SHA-pinned actions,
least-privilege CI permissions, SBOM generation, and Trivy gating on
HIGH/CRITICAL findings. Known limitations (TLS, authentication, backups,
branch protection proposal) are documented there — this starter is
production-minded infrastructure, not a deployed production system.

> **Existing volumes.** The least-privilege users are created by
> `docker/db-init/` only on first initialization of an empty volume. If you
> have a volume from an earlier version, either start fresh
> (`docker volume rm` the old volume, losing its data) or create
> `app_migrator`/`app_runtime` manually with the grants in that script.
> Migration `V2` additionally revokes any runtime access to
> `flyway_schema_history` on the next startup, including on volumes
> created before it existed.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md). Changes are tracked in
[CHANGELOG.md](CHANGELOG.md).

## License

[MIT](LICENSE) © Lucas França
