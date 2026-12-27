package io.github.lucasfranca.starter;

import io.github.lucasfranca.starter.DatabaseConfigEnvironmentPostProcessor.Config;
import org.junit.jupiter.api.Test;

import static io.github.lucasfranca.starter.DatabaseConfigEnvironmentPostProcessor.validate;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Negative tests for the database configuration: invalid values must fail
 * fast at startup with a clear message instead of producing a half-working
 * application, and the pgtest profile must be unable to reach a
 * development/production database through any single mistake.
 */
class DatabaseConfigValidationTests {

    private static final String PG_DEV = "jdbc:postgresql://127.0.0.1:54329/starter";
    private static final String PG_TEST = "jdbc:postgresql://127.0.0.1:54330/starter_test";
    private static final String[] NONE = new String[0];
    private static final String[] PGTEST = new String[]{"pgtest"};

    private static Config config(String url, String username, String password, String[] profiles) {
        return new Config(url, username, password, null, null, profiles,
                "true", "starter_test", "starter_test_app",
                10, 2, 10000L, 5000L, 600000L, 1800000L, 300000L, 60000L, null, null, null);
    }

    @Test
    void postgresRejectsMissingOrBlankPassword() {
        for (String password : new String[]{null, "", "   "}) {
            assertThatThrownBy(() -> validate(config(PG_DEV, "app_runtime", password, NONE)))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("DB_PASSWORD is required");
        }
    }

    @Test
    void postgresAcceptsNonBlankPassword() {
        assertThatCode(() -> validate(config(PG_DEV, "app_runtime", "secret", NONE)))
                .doesNotThrowAnyException();
    }

    @Test
    void separateMigrationUserRequiresItsOwnPassword() {
        Config blank = new Config(PG_DEV, "app_runtime", "secret",
                "app_migrator", " ", NONE, "true", "starter_test", "starter_test_app",
                10, 2, 10000L, 5000L, 600000L, 1800000L, 300000L, 60000L, null, null, null);
        assertThatThrownBy(() -> validate(blank))
                .hasMessageContaining("FLYWAY_PASSWORD is required");
        Config ok = new Config(PG_DEV, "app_runtime", "secret",
                "app_migrator", "migration-secret", NONE, "true", "starter_test", "starter_test_app",
                10, 2, 10000L, 5000L, 600000L, 1800000L, 300000L, 60000L, null, null, null);
        assertThatCode(() -> validate(ok)).doesNotThrowAnyException();
    }

    @Test
    void separateMigrationUserMustNotReuseRuntimePasswordFallback() {
        // Real-config regression: application.properties resolves
        // spring.flyway.password from DB_PASSWORD when FLYWAY_PASSWORD is
        // unset, so the resolved Flyway password equals the runtime one.
        // That must fail fast instead of silently migrating with the
        // runtime credential (and failing later with an auth error).
        Config fallback = new Config(PG_DEV, "app_runtime", "secret",
                "app_migrator", "secret", NONE, "true", "starter_test", "starter_test_app",
                10, 2, 10000L, 5000L, 600000L, 1800000L, 300000L, 60000L, null, null, null);
        assertThatThrownBy(() -> validate(fallback))
                .hasMessageContaining("FLYWAY_PASSWORD is required")
                .hasMessageContaining("never reused");
        // Explicitly setting FLYWAY_PASSWORD (even to the same value) is a
        // deliberate operator choice and passes.
        Config explicit = new Config(PG_DEV, "app_runtime", "secret",
                "app_migrator", "secret", NONE, "true", "starter_test", "starter_test_app",
                10, 2, 10000L, 5000L, 600000L, 1800000L, 300000L, 60000L, "secret", null, null);
        assertThatCode(() -> validate(explicit)).doesNotThrowAnyException();
        // Single-user deployment (no separate migration user) keeps the
        // fallback and passes without FLYWAY_PASSWORD.
        Config singleUser = new Config(PG_DEV, "app_runtime", "secret",
                "app_runtime", "secret", NONE, "true", "starter_test", "starter_test_app",
                10, 2, 10000L, 5000L, 600000L, 1800000L, 300000L, 60000L, null, null, null);
        assertThatCode(() -> validate(singleUser)).doesNotThrowAnyException();
    }

    @Test
    void serverTimeoutsAreValidatedFailFast() {
        // Interpolated into connection-init SQL: non-numeric, zero
        // (PostgreSQL "disabled") and incoherent values fail at startup
        // with the variable named, not inside pool initialization.
        assertThatThrownBy(() -> validate(timeouts("abc", null)))
                .hasMessageContaining("DB_STATEMENT_TIMEOUT_MS must be a positive integer");
        assertThatThrownBy(() -> validate(timeouts("30000; drop table sample_record", null)))
                .hasMessageContaining("DB_STATEMENT_TIMEOUT_MS must be a positive integer");
        assertThatThrownBy(() -> validate(timeouts(" ", null)))
                .hasMessageContaining("DB_STATEMENT_TIMEOUT_MS must be a positive integer");
        assertThatThrownBy(() -> validate(timeouts("0", null)))
                .hasMessageContaining("DB_STATEMENT_TIMEOUT_MS must be a positive integer");
        assertThatThrownBy(() -> validate(timeouts(null, "-1")))
                .hasMessageContaining("DB_LOCK_TIMEOUT_MS must be a positive integer");
        assertThatThrownBy(() -> validate(timeouts("1000", "5000")))
                .hasMessageContaining("must not exceed DB_STATEMENT_TIMEOUT_MS");
        assertThatCode(() -> validate(timeouts("30000", "5000"))).doesNotThrowAnyException();
        assertThatCode(() -> validate(timeouts(null, null))).doesNotThrowAnyException();
    }

    private static Config timeouts(String statement, String lock) {
        return new Config(PG_DEV, "app_runtime", "secret", null, null, NONE,
                "true", "starter_test", "starter_test_app",
                10, 2, 10000L, 5000L, 600000L, 1800000L, 300000L, 60000L,
                null, statement, lock);
    }

    @Test
    void h2TestDatabaseDoesNotRequirePassword() {
        assertThatCode(() -> validate(config(
                "jdbc:h2:mem:x;MODE=PostgreSQL", "sa", "", NONE))).doesNotThrowAnyException();
    }

    @Test
    void pgtestRequiresExplicitOptIn() {
        Config noOptIn = new Config(PG_TEST, "starter_test_app", "secret", null, null, PGTEST,
                null, "starter_test", "starter_test_app",
                10, 2, 10000L, 5000L, 600000L, 1800000L, 300000L, 60000L, null, null, null);
        assertThatThrownBy(() -> validate(noOptIn))
                .hasMessageContaining("STARTER_ALLOW_TEST_DATABASE=true");
    }

    @Test
    void pgtestRefusesDevelopmentDatabaseEvenWithOptIn() {
        assertThatThrownBy(() -> validate(config(PG_DEV, "starter_test_app", "secret", PGTEST)))
                .hasMessageContaining("only the exact allowlisted test database");
    }

    @Test
    void pgtestRefusesDatabaseThatMerelyContainsTest() {
        // The old guard accepted any name containing "test"; the allowlist
        // must reject lookalikes such as a production database renamed
        // "production_test_backup".
        String lookalike = "jdbc:postgresql://127.0.0.1:54330/production_test_backup";
        assertThatThrownBy(() -> validate(config(lookalike, "starter_test_app", "secret", PGTEST)))
                .hasMessageContaining("only the exact allowlisted test database");
    }

    @Test
    void pgtestRefusesReservedAllowlistOverride() {
        Config reserved = new Config(PG_DEV, "starter_test_app", "secret", null, null, PGTEST,
                "true", "starter", "starter_test_app",
                10, 2, 10000L, 5000L, 600000L, 1800000L, 300000L, 60000L, null, null, null);
        assertThatThrownBy(() -> validate(reserved)).hasMessageContaining("reserved");
    }

    @Test
    void pgtestRefusesNonTestUser() {
        assertThatThrownBy(() -> validate(config(PG_TEST, "app_runtime", "secret", PGTEST)))
                .hasMessageContaining("dedicated test user");
        assertThatThrownBy(() -> validate(config(PG_TEST, "app", "secret", PGTEST)))
                .hasMessageContaining("dedicated test user");
    }

    @Test
    void pgtestRefusesDevelopmentHostPort() {
        String devPort = "jdbc:postgresql://127.0.0.1:54329/starter_test";
        assertThatThrownBy(() -> validate(config(devPort, "starter_test_app", "secret", PGTEST)))
                .hasMessageContaining("development stack");
    }

    @Test
    void pgtestAcceptsIsolatedTestStack() {
        assertThatCode(() -> validate(config(PG_TEST, "starter_test_app", "secret", PGTEST)))
                .doesNotThrowAnyException();
        // Unix-socket URL (local validation) has no host port to refuse.
        String socket = "jdbc:postgresql://localhost/starter_test"
                + "?socketFactory=org.newsclub.net.unix.AFUNIXSocketFactory$FactoryArg"
                + "&socketFactoryArg=/tmp/run/.s.PGSQL.54330";
        assertThatCode(() -> validate(config(socket, "starter_test_app", "secret", PGTEST)))
                .doesNotThrowAnyException();
    }

    @Test
    void incoherentPoolSettingsAreRejected() {
        assertThatThrownBy(() -> validate(pool(0, 0, 10000L, 5000L, 600000L, 1800000L, 300000L, 60000L)))
                .hasMessageContaining("DB_POOL_MAX");
        assertThatThrownBy(() -> validate(pool(101, 2, 10000L, 5000L, 600000L, 1800000L, 300000L, 60000L)))
                .hasMessageContaining("between 1 and 100");
        assertThatThrownBy(() -> validate(pool(2, 5, 10000L, 5000L, 600000L, 1800000L, 300000L, 60000L)))
                .hasMessageContaining("must not exceed DB_POOL_MAX");
        assertThatThrownBy(() -> validate(pool(10, 2, 0L, 5000L, 600000L, 1800000L, 300000L, 60000L)))
                .hasMessageContaining("DB_CONNECTION_TIMEOUT_MS must be positive");
        assertThatThrownBy(() -> validate(pool(10, 2, 5000L, 5000L, 600000L, 1800000L, 300000L, 60000L)))
                .hasMessageContaining("must be lower than DB_CONNECTION_TIMEOUT_MS");
        assertThatThrownBy(() -> validate(pool(10, 2, 10000L, 5000L, 9999999L, 1800000L, 300000L, 60000L)))
                .hasMessageContaining("must not exceed DB_MAX_LIFETIME_MS");
        assertThatThrownBy(() -> validate(pool(10, 2, 10000L, 5000L, 600000L, 1800000L, 1800000L, 60000L)))
                .hasMessageContaining("DB_KEEPALIVE_MS");
        assertThatThrownBy(() -> validate(pool(10, 2, 10000L, 5000L, 600000L, 1800000L, 300000L, 1000L)))
                .hasMessageContaining("DB_LEAK_DETECTION_MS");
    }

    private static Config pool(int max, int minIdle, long conn, long validation,
                               long idle, long lifetime, long keepalive, long leak) {
        return new Config(PG_DEV, "app_runtime", "secret", null, null, NONE,
                "true", "starter_test", "starter_test_app",
                max, minIdle, conn, validation, idle, lifetime, keepalive, leak, null, null, null);
    }

    @Test
    void databaseNameAndPortParsing() {
        assertThat(DatabaseConfigEnvironmentPostProcessor.databaseName(PG_TEST)).isEqualTo("starter_test");
        assertThat(DatabaseConfigEnvironmentPostProcessor.databaseName(PG_TEST + "?sslmode=require"))
                .isEqualTo("starter_test");
        assertThat(DatabaseConfigEnvironmentPostProcessor.databaseName("jdbc:postgresql://host:5432/")).isNull();
        assertThat(DatabaseConfigEnvironmentPostProcessor.databaseName(null)).isNull();
        assertThat(DatabaseConfigEnvironmentPostProcessor.hostPort(PG_TEST)).isEqualTo(54330);
        assertThat(DatabaseConfigEnvironmentPostProcessor.hostPort(
                "jdbc:postgresql://localhost/starter_test")).isNull();
    }
}
