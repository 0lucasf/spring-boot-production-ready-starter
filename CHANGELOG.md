# Changelog

All notable changes to this project are documented here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and versions follow
[Semantic Versioning](https://semver.org/).

## [Unreleased]

### Fixed

- README badges/text and architecture diagrams now state Spring Boot
  4.2.1, matching `pom.xml` (they still said 4.1.4 after the Dependabot
  parent bump). Historical changelog entries and the versioned evidence
  snapshot keep the version they were recorded with.
- `CONTRIBUTING.md` development commands synchronized with the isolated
  test stack (opt-in, dedicated test user/credential, exact allowlist,
  external development volume).
- Runtime role no longer has any access to `flyway_schema_history`:
  default privileges granted it DML on every migrator-created table;
  Java migration `V2` revokes all privileges from `app_runtime` and
  `PUBLIC` (schema-qualified; no-op on H2/single-user stacks, applied on
  next startup for existing databases, future application tables keep
  runtime DML). Proven by negative tests (select/insert/update/delete/
  truncate denied, privilege matrix empty) in CI against the Compose
  stack and by the opt-in `FlywayHistoryPrivilegeTests` (39 tests total,
  that one skipped without split-role environment).
- A separate Flyway migration user without `FLYWAY_PASSWORD` now fails
  fast at startup instead of silently falling back to the runtime
  `DB_PASSWORD` (single-user deployments keep the fallback).
- `DB_STATEMENT_TIMEOUT_MS` / `DB_LOCK_TIMEOUT_MS` are validated as
  positive, coherent integers at startup before being interpolated into
  the pool connection-init SQL.

## [0.3.0] - 2026-12-26

### Added

- Layered test-database isolation: explicit opt-in, exact allowlist
  (reserved names refused), dedicated test user/credential, development
  port refused; development Compose volume is external so no
  `docker compose down -v` variant can delete development data.
- Least-privilege database users (`app_runtime` DML only, `app_migrator`
  owns schema, bootstrap superuser unused by the app), server-side
  statement/lock timeouts, error responses without leaked details,
  read-only capability-dropped app container.
- Graceful-shutdown test with a request genuinely in flight (timed),
  read-committed visibility and atomic batch-rollback tests (36 total).
- CI: assert-script with deliberate-regression self-test, least-privilege
  and container-identity recovery proofs, graceful shutdown under load,
  Trivy report artifact; Dependabot never proposes a Java major.

### Fixed

- CI blank-password check false positive (`set +e` + separate `test`/`grep`
  could pass when the exit code was wrong): both conditions are now
  mandatory in `scripts/ci/assert-command-rejected.sh`.
- `compose.test.yaml` isolated disposable PostgreSQL (project
  `starter-test`, database `starter_test`, port 54330); README (EN/PT)
  quick-start synchronized with the real commands.

## [0.2.0] - 2026-12-26

### Added

- Actuator liveness/readiness probes (readiness includes the database);
  only `health` is exposed, with no details or components.
- Graceful shutdown (`server.shutdown=graceful`, Compose grace period)
  and structured ECS JSON console logs.
- Fail-fast production configuration validation: blank `DB_PASSWORD` is
  rejected for PostgreSQL, incoherent pool/timeout settings are rejected,
  and the `pgtest` profile only runs against a database named `*test*`.
- CycloneDX SBOM generated on `package` (all scopes) and scanned by Trivy
  in CI; Dependabot for Maven, Docker and GitHub Actions (review + green
  CI required, nothing auto-merges).
- Regression tests: health endpoints, negative configuration, and the
  production `application.properties` validated directly (25 tests total).

### Fixed

- Docker CI check no longer accepts HTTP 404/500/503 as "app is up": it
  requires readiness `200` with `"status":"UP"`, verifies liveness, hidden
  actuator endpoints, structured logs, database-outage recovery without
  restart, and clean graceful-shutdown exit code.
- `DB_PASSWORD` no longer defaults to empty in production or `pgtest`
  configuration; Flyway `clean` is disabled everywhere.

## [0.1.0] - 2026-12-26

### Added

- Spring Boot 4.1.4 on Java 21 LTS with Maven Wrapper 3.9.11 and
  `distributionSha256Sum` verification.
- PostgreSQL 16 with Flyway-owned schema (`ddl-auto=validate`) and a minimal
  sample entity.
- HikariCP pool and timeouts configurable via environment variables;
  mandatory `DB_PASSWORD` with no default.
- Multi-stage Dockerfile (Alpine JRE, non-root) and Docker Compose with
  database healthcheck and loopback-only ports; images pinned by digest.
- GitHub Actions CI pinned by SHA: integration tests against real PostgreSQL
  over TCP, Docker/Compose verification, abrupt-crash recovery test, and
  Trivy vulnerability/secret/misconfiguration auditing.
- 11 integration tests: persistence, update/delete, commit/rollback,
  mid-transaction failure, pool recovery, concurrent inserts, optimistic
  locking under contention, pool-exhaustion timeout, and Flyway state.
- README in English and Brazilian Portuguese, SECURITY.md, CONTRIBUTING.md,
  setup/recovery scripts, and MIT license.
