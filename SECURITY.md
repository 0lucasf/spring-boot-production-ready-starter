# Security Policy

## Supported versions

The latest release on the `main` branch is supported with security fixes.

## Reporting a vulnerability

Please report vulnerabilities privately through GitHub Security Advisories
("Report a vulnerability" under the Security tab) instead of opening a public
issue. Include steps to reproduce and the affected version. You can expect an
initial response within a few days.

## Security defaults in this starter

- No default database password: `DB_PASSWORD` is required, has no fallback,
  and blank values are rejected at startup for PostgreSQL.
- Only the Actuator `health` endpoint is exposed (liveness/readiness probes,
  no details/components); `env`, `metrics`, `beans` etc. return 404.
- Flyway `clean` is disabled. Integration tests (`pgtest`) are guarded in
  layers: explicit opt-in, exact database allowlist (reserved names can
  never be allowlisted), dedicated test user, and refusal of the
  development host port. The development Compose volume is external, so
  `docker compose down -v` cannot delete development data.
- Least-privilege database users in Compose: `app_runtime` has DML only
  (no DDL), `app_migrator` owns the schema and runs Flyway, and the
  bootstrap superuser is never used by the application. Server-side
  `statement_timeout`/`lock_timeout` bound every pooled connection.
- Error responses never include messages, binding errors or stack traces;
  SQL logging is off.
- Credentials only via environment variables; `.env` files are git-ignored.
- Container runs as a non-root user with a read-only filesystem, all
  capabilities dropped, `no-new-privileges`, and PID/memory limits;
  published ports bind to loopback only.
- Docker images are pinned by digest; GitHub Actions are pinned by SHA with
  least-privilege `permissions`.
- Maven Wrapper verifies the Maven distribution with `distributionSha256Sum`.
- CI runs Trivy on the built image and on the CycloneDX SBOM (transitive
  and dev/test dependencies included), failing on HIGH/CRITICAL findings,
  and scans the repository for secrets and misconfigurations.
- Dependabot proposes Maven/Docker/Actions updates weekly; each update
  needs maintainer review and a fully green CI before merging.

These defaults reduce risk; they do not replace an application-level security
review (authentication, authorization, input validation, TLS, backups).

## Known limitations (not provided by this starter)

- No TLS termination, authentication/authorization, rate limiting, or
  audit logging for business operations — the sample entity has no API.
- No backup/restore automation or disaster-recovery runbook; the external
  development volume protects against accidental Compose teardown, not
  against disk loss.
- Database credentials are environment variables; a production deployment
  should use a secret manager and rotate the three Compose passwords.
- The `apk upgrade` in the runtime image trades bit-for-bit OS-layer
  reproducibility for patched packages (see Dockerfile); the jar itself is
  reproducible (`project.build.outputTimestamp`).
- Branch protection is proposed in `docs/branch-protection-proposal.md`
  but not enforced by this repository's files; a maintainer must enable it
  in GitHub settings.
