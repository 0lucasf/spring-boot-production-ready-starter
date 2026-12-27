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
# Isolated test stack (project starter-test, database starter_test,
# port 127.0.0.1:54330, disposable starter-test-db volume, dedicated
# user starter_test_app with its own credential):
export TEST_DB_PASSWORD='choose-a-disposable-test-password'
docker compose -f compose.test.yaml up -d --wait db
STARTER_ALLOW_TEST_DATABASE=true \
DB_URL=jdbc:postgresql://127.0.0.1:54330/starter_test \
DB_USERNAME=starter_test_app DB_PASSWORD="$TEST_DB_PASSWORD" \
  ./mvnw -Dspring.profiles.active=pgtest test
docker compose -f compose.test.yaml down -v   # disposable test volume only
```

The development stack is separate in every dimension (project
`starter-dev`, database `starter`, port 127.0.0.1:54329) and its volume
`starter-dev-db` is **external**, so no `docker compose down -v` variant
can delete development data — removing it is an explicit
`docker volume rm starter-dev-db`. Defense in depth in code: the
`pgtest` profile refuses to start unless all of these hold — explicit
opt-in `STARTER_ALLOW_TEST_DATABASE=true`, database name exactly on the
allowlist (`starter_test` by default; reserved names such as `starter`
can never be allowlisted, and a name merely containing "test" is
refused), dedicated test user `starter_test_app`, and host port other
than the development port 54329.

## Pull requests

Describe what changed, why, and how you tested it. CI must be green,
including the Docker, crash-recovery, and Trivy jobs. Update
`CHANGELOG.md` under "Unreleased".
