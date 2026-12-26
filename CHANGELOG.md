# Changelog

All notable changes to this project are documented here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and versions follow
[Semantic Versioning](https://semver.org/).

## [Unreleased]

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
