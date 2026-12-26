package io.github.lucasfranca.starter;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;

import java.util.Arrays;

/**
 * Fail-fast validation of the production database configuration, before any
 * datasource is created:
 *
 * <ul>
 *   <li>PostgreSQL requires a non-blank password (no default, no empty
 *       {@code DB_PASSWORD}).</li>
 *   <li>Pool sizes and timeouts must be positive and coherent with each
 *       other.</li>
 *   <li>The {@code pgtest} profile only runs against a database whose name
 *       contains {@code test}, so integration tests cannot accidentally
 *       touch real data.</li>
 * </ul>
 *
 * Non-PostgreSQL URLs (the H2 test database) skip the password rule.
 */
public class DatabaseConfigEnvironmentPostProcessor implements EnvironmentPostProcessor {

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        validate(
                environment.getProperty("spring.datasource.url"),
                environment.getProperty("spring.datasource.password"),
                environment.getActiveProfiles(),
                environment.getProperty("spring.datasource.hikari.maximum-pool-size", Integer.class),
                environment.getProperty("spring.datasource.hikari.minimum-idle", Integer.class),
                environment.getProperty("spring.datasource.hikari.connection-timeout", Long.class),
                environment.getProperty("spring.datasource.hikari.validation-timeout", Long.class),
                environment.getProperty("spring.datasource.hikari.idle-timeout", Long.class),
                environment.getProperty("spring.datasource.hikari.max-lifetime", Long.class));
    }

    static void validate(String url, String password, String[] activeProfiles,
                         Integer maxPool, Integer minIdle, Long connectionTimeout,
                         Long validationTimeout, Long idleTimeout, Long maxLifetime) {
        boolean postgres = url != null && url.startsWith("jdbc:postgresql:");
        if (postgres && (password == null || password.isBlank())) {
            throw new IllegalStateException(
                    "DB_PASSWORD is required and must not be blank when using PostgreSQL. "
                            + "Set it in the environment; there is intentionally no default.");
        }
        if (postgres && activeProfiles != null
                && Arrays.asList(activeProfiles).contains("pgtest")) {
            String database = databaseName(url);
            if (database == null || !database.toLowerCase().contains("test")) {
                throw new IllegalStateException(
                        "The pgtest profile refuses to run against database '" + database
                                + "': the database name must contain 'test' so integration "
                                + "tests cannot touch real data.");
            }
        }
        if (maxPool != null && maxPool < 1) {
            throw new IllegalStateException("DB_POOL_MAX must be at least 1, got " + maxPool);
        }
        if (minIdle != null && minIdle < 0) {
            throw new IllegalStateException("DB_POOL_MIN_IDLE must not be negative, got " + minIdle);
        }
        if (maxPool != null && minIdle != null && minIdle > maxPool) {
            throw new IllegalStateException(
                    "DB_POOL_MIN_IDLE (" + minIdle + ") must not exceed DB_POOL_MAX (" + maxPool + ")");
        }
        requirePositive("DB_CONNECTION_TIMEOUT_MS", connectionTimeout);
        requirePositive("DB_VALIDATION_TIMEOUT_MS", validationTimeout);
        requirePositive("DB_IDLE_TIMEOUT_MS", idleTimeout);
        requirePositive("DB_MAX_LIFETIME_MS", maxLifetime);
        if (connectionTimeout != null && validationTimeout != null
                && validationTimeout >= connectionTimeout) {
            throw new IllegalStateException(
                    "DB_VALIDATION_TIMEOUT_MS (" + validationTimeout
                            + ") must be lower than DB_CONNECTION_TIMEOUT_MS (" + connectionTimeout + ")");
        }
        if (idleTimeout != null && maxLifetime != null && idleTimeout > maxLifetime) {
            throw new IllegalStateException(
                    "DB_IDLE_TIMEOUT_MS (" + idleTimeout
                            + ") must not exceed DB_MAX_LIFETIME_MS (" + maxLifetime + ")");
        }
    }

    private static void requirePositive(String name, Long value) {
        if (value != null && value <= 0) {
            throw new IllegalStateException(name + " must be positive, got " + value);
        }
    }

    /** Database name from a JDBC PostgreSQL URL, or {@code null} if absent. */
    static String databaseName(String url) {
        if (url == null) {
            return null;
        }
        String withoutQuery = url.split("\\?", 2)[0];
        int slash = withoutQuery.lastIndexOf('/');
        if (slash < 0 || slash == withoutQuery.length() - 1) {
            return null;
        }
        return withoutQuery.substring(slash + 1);
    }
}
