# CI evidence snapshot — 0.3.0 @ 52771ef

Sanitized summary of one green CI run. No credentials, container IDs,
runner paths or raw environment values are reproduced here; the
workflow itself (`.github/workflows/ci.yml` at this commit) is the
exact, public definition of every check below.

| | |
|---|---|
| Version | 0.3.0 |
| Commit | [`52771efa5ca908fe19955e3215f692f04f495b6d`](https://github.com/0lucasf/spring-boot-production-ready-starter/commit/52771efa5ca908fe19955e3215f692f04f495b6d) |
| CI run | [52041356513](https://github.com/0lucasf/spring-boot-production-ready-starter/actions/runs/52041356513), started 2026-12-27T01:59:36Z, conclusion **success** |
| Java | Temurin 21.0.13.1 (JDK 21) |
| Maven | 3.9.11 via Maven Wrapper 3.3.4 |
| Spring Boot | 4.1.4 |
| PostgreSQL | 16, image pinned by digest in the workflow |

## Jobs — 4/4 success

| Job | What it proves |
|---|---|
| Integration tests (real PostgreSQL, TCP) | Full JUnit suite against real PostgreSQL over TCP |
| Docker and Docker Compose | Image build, Compose stack, least-privilege negatives, outage/recovery, graceful shutdown |
| Recovery after abrupt PostgreSQL shutdown | Suite before and after `SIGKILL` of PostgreSQL on the disposable test volume |
| Vulnerability audit (Trivy) | Reproducible jar, CycloneDX SBOM, Trivy image/filesystem/SBOM scans |

## Tests — 39 JUnit, all executed in CI

Surefire text summaries: [`surefire/`](surefire/). In the
PostgreSQL-TCP job the suite reports
`Tests run: 39, Failures: 0, Errors: 0, Skipped: 1` — the skipped
test is the opt-in `FlywayHistoryPrivilegeTests`, which needs
split database roles and is executed by the Docker/Compose job
against the Compose stack (`Tests run: 1, Failures: 0, Skipped: 0`).
So all 39 distinct tests ran green in this CI run. The
crash-recovery job ran the full suite twice more (before the crash
and against the recovered database), same result.

| Test class | Tests | Skipped (TCP job) |
|---|---:|---:|
| DatabaseConfigValidationTests | 15 | 0 |
| StarterApplicationTests | 7 | 0 |
| HealthEndpointTests | 4 | 0 |
| ProductionConfigTests | 5 | 0 |
| RecoveryAndConcurrencyTests | 3 | 0 |
| TransactionIntegrityTests | 2 | 0 |
| GracefulShutdownTests | 1 | 0 |
| PoolTimeoutTests | 1 | 0 |
| FlywayHistoryPrivilegeTests | 1 | 1 (runs in Docker job) |
| **Total** | **39** | **1** |

### Critical tests repeated 50× (local evidence, not CI)

During development the critical subset (transaction rollback,
concurrent inserts, optimistic locking, recovery/concurrency, pool
timeout, health, configuration validation) was repeated 50 times
locally against real PostgreSQL — 50/50 green, zero failures. This
is declared local evidence: there is no CI log or artifact for the
50× runs, and the exact original command was not versioned. An
equivalent reproduction (JDK 21 + the disposable test database):

```bash
export TEST_DB_PASSWORD='choose-a-throwaway-test-password'
docker compose -f compose.test.yaml up -d db
for i in $(seq 1 50); do
  DB_URL=jdbc:postgresql://127.0.0.1:54330/starter_test \
  DB_USERNAME=starter_test_app DB_PASSWORD="$TEST_DB_PASSWORD" \
  STARTER_ALLOW_TEST_DATABASE=true \
    ./mvnw -B -Dspring.profiles.active=pgtest \
      -Dtest=StarterApplicationTests,RecoveryAndConcurrencyTests,PoolTimeoutTests,TransactionIntegrityTests,HealthEndpointTests,DatabaseConfigValidationTests \
      test || break
done
docker compose -f compose.test.yaml down -v
```

## Flyway / least-privilege negatives (Docker job)

Asserted against the Compose stack with split roles
(`app_migrator` owns the schema, `app_runtime` is DML-only).
Every negative is checked with a script that requires both a
non-zero exit code **and** the expected error message:

- `sample_record` owner is `app_migrator`; runtime can
  select/insert/delete on application tables, including a table
  created after the migrations (default privileges).
- Runtime `CREATE TABLE` → `permission denied for schema public`.
- Runtime `DROP TABLE sample_record` → `must be owner of table`.
- Runtime select, insert, update, delete and truncate on
  `flyway_schema_history` → `permission denied` (all five).
- Privilege matrix check: `has_table_privilege('app_runtime',
  'flyway_schema_history', 'SELECT,INSERT,UPDATE,DELETE,TRUNCATE,REFERENCES,TRIGGER')`
  is `f`; the migrator can still read the history.
- Startup negatives: blank `DB_PASSWORD` is rejected; a separate
  Flyway user without `FLYWAY_PASSWORD` is rejected (no runtime
  fallback); a non-numeric statement timeout is rejected fail-fast.

## Docker, recovery and graceful shutdown (Docker job)

- Readiness returns HTTP 200 `{"status":"UP"}` (404/500/503 fail
  the job); liveness is UP; `/actuator/env`, `/actuator/metrics`
  and `/` return 404; logs are structured ECS JSON.
- Database outage: readiness goes 503 while liveness stays UP.
  When the database returns, readiness is 200 again **without an
  app restart** (identical container identity before/after).
- Graceful shutdown with a request genuinely in flight: the
  in-flight readiness request completed with HTTP 200 `UP`,
  shutdown took **1218 ms** in this run, exit code 143 (JVM on
  SIGTERM after clean shutdown; 137 would mean forced SIGKILL),
  `Graceful shutdown complete` in the logs, and new requests are
  refused afterwards.
- The external development volume survives `docker compose down -v`.

## Crash recovery (recovery job)

PostgreSQL on the disposable test volume was killed abruptly
(`SIGKILL`) after a marker row was written and checkpointed. After
restarting on the same volume the marker was intact
(`marker after crash: before-crash`) and the full suite passed
again against the recovered database.

## Reproducible jar

Two clean builds in the audit job produced a bit-for-bit identical
jar:

```
c342cf23810a201249bc97370f8ed2ce4de9e55370f4030867e27cf0485cec3b  target/spring-boot-production-ready-starter-0.3.0.jar
```

## SBOM

[`bom.json`](bom.json) — CycloneDX 1.6, generated by
`cyclonedx-maven-plugin` 2.9.3 during `package`, all scopes
(including test/dev), 127 components. SHA-256 of the file is in
[`SHA256SUMS.txt`](SHA256SUMS.txt).

## Trivy (0.77.0, image pinned by digest, HIGH/CRITICAL fail the job)

- Image scan (OS + jar): **0 vulnerabilities** —
  [`trivy-image-report.txt`](trivy-image-report.txt)
  (Alpine 3.24.4 base and `app/app.jar` both clean).
- Filesystem scan (secrets + misconfiguration): **0 findings**
  (Dockerfile clean; `pom.xml` not applicable to those scanners).
- SBOM scan (transitive and dev dependencies): **0 HIGH/CRITICAL**.

## How this snapshot was sanitized

Copied from the run's artifacts: Surefire `.txt` summaries only
(XML excluded — it embeds environment system properties), the
CycloneDX SBOM (checked: no paths, credentials or personal data),
and the Trivy image report. Everything else above is a summary of
asserted CI steps and their public results, with throwaway CI
credentials, container IDs and runner paths omitted.
