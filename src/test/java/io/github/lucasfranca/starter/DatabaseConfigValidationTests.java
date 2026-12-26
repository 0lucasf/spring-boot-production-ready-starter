package io.github.lucasfranca.starter;

import org.junit.jupiter.api.Test;

import static io.github.lucasfranca.starter.DatabaseConfigEnvironmentPostProcessor.validate;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Negative tests for the production database configuration: invalid values
 * must fail fast at startup with a clear message instead of producing a
 * half-working application.
 */
class DatabaseConfigValidationTests {

    private static final String PG = "jdbc:postgresql://127.0.0.1:54329/starter";
    private static final String PG_TEST = "jdbc:postgresql://127.0.0.1:54329/starter_test";
    private static final String[] NONE = new String[0];

    @Test
    void postgresRejectsMissingOrBlankPassword() {
        assertThatThrownBy(() -> validate(PG, null, NONE, 10, 2, 10000L, 5000L, 600000L, 1800000L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DB_PASSWORD is required");
        assertThatThrownBy(() -> validate(PG, "", NONE, 10, 2, 10000L, 5000L, 600000L, 1800000L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DB_PASSWORD is required");
        assertThatThrownBy(() -> validate(PG, "   ", NONE, 10, 2, 10000L, 5000L, 600000L, 1800000L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DB_PASSWORD is required");
    }

    @Test
    void postgresAcceptsNonBlankPassword() {
        assertThatCode(() -> validate(PG, "secret", NONE, 10, 2, 10000L, 5000L, 600000L, 1800000L))
                .doesNotThrowAnyException();
    }

    @Test
    void h2TestDatabaseDoesNotRequirePassword() {
        assertThatCode(() -> validate("jdbc:h2:mem:x;MODE=PostgreSQL", "", NONE,
                10, 2, 10000L, 5000L, 600000L, 1800000L)).doesNotThrowAnyException();
    }

    @Test
    void pgtestProfileRefusesNonTestDatabase() {
        assertThatThrownBy(() -> validate(PG, "secret", new String[]{"pgtest"},
                10, 2, 10000L, 5000L, 600000L, 1800000L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("must contain 'test'");
        assertThatCode(() -> validate(PG_TEST, "secret", new String[]{"pgtest"},
                10, 2, 10000L, 5000L, 600000L, 1800000L)).doesNotThrowAnyException();
    }

    @Test
    void incoherentPoolSettingsAreRejected() {
        assertThatThrownBy(() -> validate(PG, "s", NONE, 0, 0, 10000L, 5000L, 600000L, 1800000L))
                .hasMessageContaining("DB_POOL_MAX");
        assertThatThrownBy(() -> validate(PG, "s", NONE, 2, 5, 10000L, 5000L, 600000L, 1800000L))
                .hasMessageContaining("must not exceed DB_POOL_MAX");
        assertThatThrownBy(() -> validate(PG, "s", NONE, 10, 2, 0L, 5000L, 600000L, 1800000L))
                .hasMessageContaining("DB_CONNECTION_TIMEOUT_MS must be positive");
        assertThatThrownBy(() -> validate(PG, "s", NONE, 10, 2, 5000L, 5000L, 600000L, 1800000L))
                .hasMessageContaining("must be lower than DB_CONNECTION_TIMEOUT_MS");
        assertThatThrownBy(() -> validate(PG, "s", NONE, 10, 2, 10000L, 5000L, 9999999L, 1800000L))
                .hasMessageContaining("must not exceed DB_MAX_LIFETIME_MS");
    }

    @Test
    void databaseNameParsing() {
        assertThat(DatabaseConfigEnvironmentPostProcessor.databaseName(PG_TEST)).isEqualTo("starter_test");
        assertThat(DatabaseConfigEnvironmentPostProcessor.databaseName(PG_TEST + "?sslmode=require"))
                .isEqualTo("starter_test");
        assertThat(DatabaseConfigEnvironmentPostProcessor.databaseName("jdbc:postgresql://host:5432/")).isNull();
        assertThat(DatabaseConfigEnvironmentPostProcessor.databaseName(null)).isNull();
    }
}
