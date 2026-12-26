# Contributing

Thanks for your interest in improving this starter.

## Ground rules

- Keep the starter minimal: infrastructure defaults and their tests, no
  business features.
- Every behavioral change needs a test. Integration behavior should be proven
  against real PostgreSQL (profile `pgtest`), not only H2.
- No hardcoded credentials, tokens, or personal data — configuration goes
  through environment variables.
- Keep GitHub Actions pinned by SHA and Docker images pinned by digest when
  updating them, and mention the new version in the pull request.
- Do not weaken security defaults (required password, non-root container,
  Trivy gate) without a documented reason.

## Development

```bash
./mvnw test                                   # fast suite (H2)
export DB_PASSWORD='choose-a-strong-local-password'
# Isolated test stack (starter_test, port 54330, starter-test-db volume):
docker compose -f compose.test.yaml up -d --wait db
DB_URL=jdbc:postgresql://127.0.0.1:54330/starter_test DB_USERNAME=app \
  ./mvnw -Dspring.profiles.active=pgtest test
docker compose -f compose.test.yaml down -v   # disposable test volume only
```

Never clean up tests with a plain `docker compose down -v`: that targets the
development stack and deletes the `starter-db` volume. The `pgtest` profile
also refuses to run against a database whose name does not contain `test`.

## Pull requests

Describe what changed, why, and how you tested it. CI must be green,
including the Docker, crash-recovery, and Trivy jobs. Update
`CHANGELOG.md` under "Unreleased".
