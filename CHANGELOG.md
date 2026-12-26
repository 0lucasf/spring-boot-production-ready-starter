# Changelog

All notable changes to this project are documented here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and versions follow
[Semantic Versioning](https://semver.org/).

## [Unreleased]

### Added

- `compose.test.yaml`: isolated disposable PostgreSQL for integration tests
  (project `starter-test`, database `starter_test`, port 54330, volume
  `starter-test-db`), so test cleanup (`down -v`) can never delete the
  development database/volume. The CI crash-recovery job now uses it.

### Fixed

- README (EN/PT) and CONTRIBUTING quick-start no longer point the `pgtest`
  suite at a database the documented commands never create, and no longer
  recommend a plain `docker compose down -v` after tests (that deleted the
  development volume). Clone step, prerequisites, ports, and the full
  environment-variable table were also completed/synchronized.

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
