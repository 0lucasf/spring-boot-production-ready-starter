# Security Policy

## Supported versions

The latest release on the `main` branch is supported with security fixes.

## Reporting a vulnerability

Please report vulnerabilities privately through GitHub Security Advisories
("Report a vulnerability" under the Security tab) instead of opening a public
issue. Include steps to reproduce and the affected version. You can expect an
initial response within a few days.

## Security defaults in this starter

- No default database password: `DB_PASSWORD` is required and has no fallback.
- Credentials only via environment variables; `.env` files are git-ignored.
- Container runs as a non-root user; published ports bind to loopback only.
- Docker images are pinned by digest; GitHub Actions are pinned by SHA with
  least-privilege `permissions`.
- Maven Wrapper verifies the Maven distribution with `distributionSha256Sum`.
- CI runs Trivy on the built image and fails on HIGH/CRITICAL findings, and
  scans the repository for secrets and misconfigurations.

These defaults reduce risk; they do not replace an application-level security
review (authentication, authorization, input validation, TLS, backups).
