package io.github.lucasfranca.starter;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;

import java.util.Arrays;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fail-fast validation of the database configuration, before any datasource
 * is created:
 *
 * <ul>
 *   <li>PostgreSQL requires a non-blank password (no default, no empty
 *       {@code DB_PASSWORD}); a separate Flyway migration user, when
 *       configured, also requires its own non-blank password.</li>
 *   <li>Pool sizes and timeouts must be positive, bounded and coherent,
 *       including the server-side statement/lock timeouts that are
 *       interpolated into the pool connection-init SQL.</li>
 *   <li>The {@code pgtest} profile is guarded in layers so integration
 *       tests cannot touch development/production data by mistake:
 *       explicit opt-in ({@code STARTER_ALLOW_TEST_DATABASE=true}), an
 *       exact database-name allowlist (default {@code starter_test},
 *       never a reserved name such as {@code starter}), a dedicated test
 *       user (default {@code starter_test_app}), and refusal of the
 *       development host port (54329).</li>
 * </ul>
 *
 * Non-PostgreSQL URLs (the H2 test database) skip the password rule.
 */
public class DatabaseConfigEnvironmentPostProcessor implements EnvironmentPostProcessor {

    /** Host port of the development Compose stack; pgtest must never use it. */
    static final int DEV_HOST_PORT = 54329;
    static final String DEFAULT_TEST_DATABASE = "starter_test";
    static final String DEFAULT_TEST_USERNAME = "starter_test_app";
    private static final Set<String> RESERVED_DATABASES =
            Set.of("starter", "postgres", "production", "prod", "template0", "template1");
    private static final Pattern HOST_PORT = Pattern.compile("://[^/:?]+:(\\d+)");

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        validate(new Config(
                environment.getProperty("spring.datasource.url"),
                environment.getProperty("spring.datasource.username"),
                environment.getProperty("spring.datasource.password"),
                environment.getProperty("spring.flyway.user"),
                environment.getProperty("spring.flyway.password"),
                environment.getActiveProfiles(),
                environment.getProperty("STARTER_ALLOW_TEST_DATABASE"),
                environment.getProperty("STARTER_TEST_DATABASE_NAME", DEFAULT_TEST_DATABASE),
                environment.getProperty("STARTER_TEST_USERNAME", DEFAULT_TEST_USERNAME),
                environment.getProperty("spring.datasource.hikari.maximum-pool-size", Integer.class),
                environment.getProperty("spring.datasource.hikari.minimum-idle", Integer.class),
                environment.getProperty("spring.datasource.hikari.connection-timeout", Long.class),
                environment.getProperty("spring.datasource.hikari.validation-timeout", Long.class),
                environment.getProperty("spring.datasource.hikari.idle-timeout", Long.class),
                environment.getProperty("spring.datasource.hikari.max-lifetime", Long.class),
                environment.getProperty("spring.datasource.hikari.keepalive-time", Long.class),
                environment.getProperty("spring.datasource.hikari.leak-detection-threshold", Long.class),
                environment.getProperty("FLYWAY_PASSWORD"),
                environment.getProperty("DB_STATEMENT_TIMEOUT_MS"),
                environment.getProperty("DB_LOCK_TIMEOUT_MS")));
    }

    record Config(String url, String username, String password,
                  String flywayUser, String flywayPassword, String[] activeProfiles,
                  String testOptIn, String allowedTestDatabase, String allowedTestUsername,
                  Integer maxPool, Integer minIdle, Long connectionTimeout,
                  Long validationTimeout, Long idleTimeout, Long maxLifetime,
                  Long keepaliveTime, Long leakDetectionThreshold,
                  String flywayPasswordEnv, String statementTimeout, String lockTimeout) {
    }

    static void validate(Config c) {
        boolean postgres = c.url() != null && c.url().startsWith("jdbc:postgresql:");
        if (postgres && (c.password() == null || c.password().isBlank())) {
            throw new IllegalStateException(
                    "DB_PASSWORD is required and must not be blank when using PostgreSQL. "
                            + "Set it in the environment; there is intentionally no default.");
        }
        if (postgres && c.flywayUser() != null && !c.flywayUser().isBlank()
                && !c.flywayUser().equals(c.username())
                && (c.flywayPassword() == null || c.flywayPassword().isBlank())) {
            throw new IllegalStateException(
                    "FLYWAY_PASSWORD is required and must not be blank when a separate "
                            + "migration user (FLYWAY_USERNAME) is configured.");
        }
        // application.properties falls back to DB_PASSWORD so single-user
        // deployments keep working. With a separate migration user that
        // fallback must not silently substitute the runtime password: if
        // FLYWAY_PASSWORD itself is unset and the resolved Flyway password
        // is exactly the datasource password, it came from the fallback.
        // (An explicitly configured, different Flyway password from another
        // config source still passes; setting FLYWAY_PASSWORD explicitly,
        // even to the same value, also passes.)
        if (postgres && c.flywayUser() != null && !c.flywayUser().isBlank()
                && !c.flywayUser().equals(c.username())
                && (c.flywayPasswordEnv() == null || c.flywayPasswordEnv().isBlank())
                && c.flywayPassword() != null && c.flywayPassword().equals(c.password())) {
            throw new IllegalStateException(
                    "FLYWAY_PASSWORD is required and must not be blank when a separate "
                            + "migration user (FLYWAY_USERNAME) is configured; the runtime "
                            + "DB_PASSWORD is never reused for migrations.");
        }
        if (postgres && c.activeProfiles() != null
                && Arrays.asList(c.activeProfiles()).contains("pgtest")) {
            validateTestDatabase(c);
        }
        validatePool(c);
        validateServerTimeouts(c);
    }

    /**
     * DB_STATEMENT_TIMEOUT_MS / DB_LOCK_TIMEOUT_MS are interpolated into the
     * Hikari connection-init SQL, so they are validated here as plain
     * positive integers (milliseconds) before any datasource exists: a
     * non-numeric or incoherent value fails fast with a clear message
     * instead of breaking pool initialization (or the SQL) later. Zero is
     * rejected because in PostgreSQL it disables the timeout, which would
     * silently remove the guardrail.
     */
    private static void validateServerTimeouts(Config c) {
        long statement = parseTimeoutMs("DB_STATEMENT_TIMEOUT_MS", c.statementTimeout(), 30000L);
        long lock = parseTimeoutMs("DB_LOCK_TIMEOUT_MS", c.lockTimeout(), 5000L);
        if (lock > statement) {
            throw new IllegalStateException(
                    "DB_LOCK_TIMEOUT_MS (" + lock + ") must not exceed "
                            + "DB_STATEMENT_TIMEOUT_MS (" + statement + ")");
        }
    }

    private static long parseTimeoutMs(String name, String raw, long defaultValue) {
        if (raw == null) {
            return defaultValue;
        }
        // Blank is not "unset": the property placeholder would resolve to
        // an empty string inside the connection-init SQL, so reject it
        // here with the same clear message.
        if (raw.isBlank()) {
            throw new IllegalStateException(
                    name + " must be a positive integer (milliseconds), got a blank value");
        }
        long value;
        try {
            value = Long.parseLong(raw.trim());
        } catch (NumberFormatException e) {
            throw new IllegalStateException(
                    name + " must be a positive integer (milliseconds), got '" + raw + "'");
        }
        if (value <= 0 || value > Integer.MAX_VALUE) {
            throw new IllegalStateException(
                    name + " must be a positive integer (milliseconds), got " + value);
        }
        return value;
    }

    private static void validateTestDatabase(Config c) {
        if (!"true".equalsIgnoreCase(c.testOptIn() == null ? "" : c.testOptIn().trim())) {
            throw new IllegalStateException(
                    "The pgtest profile requires explicit opt-in: set "
                            + "STARTER_ALLOW_TEST_DATABASE=true to confirm the target is a "
                            + "disposable test database.");
        }
        String database = databaseName(c.url());
        String allowed = c.allowedTestDatabase() == null ? "" : c.allowedTestDatabase().trim();
        if (allowed.isEmpty() || RESERVED_DATABASES.contains(allowed.toLowerCase())) {
            throw new IllegalStateException(
                    "STARTER_TEST_DATABASE_NAME '" + allowed + "' is reserved and can never "
                            + "be a test database.");
        }
        if (!allowed.equals(database)) {
            throw new IllegalStateException(
                    "The pgtest profile refuses to run against database '" + database
                            + "': only the exact allowlisted test database '" + allowed
                            + "' is accepted, so integration tests cannot touch real data.");
        }
        String allowedUser = c.allowedTestUsername() == null ? "" : c.allowedTestUsername().trim();
        if (allowedUser.isEmpty() || !allowedUser.equals(c.username())) {
            throw new IllegalStateException(
                    "The pgtest profile refuses user '" + c.username() + "': only the "
                            + "dedicated test user '" + allowedUser + "' is accepted, so test "
                            + "credentials stay separate from development/production.");
        }
        Integer port = hostPort(c.url());
        if (port != null && port == DEV_HOST_PORT) {
            throw new IllegalStateException(
                    "The pgtest profile refuses host port " + DEV_HOST_PORT
                            + " (the development stack); use the isolated test stack port.");
        }
    }

    private static void validatePool(Config c) {
        if (c.maxPool() != null && (c.maxPool() < 1 || c.maxPool() > 100)) {
            throw new IllegalStateException(
                    "DB_POOL_MAX must be between 1 and 100, got " + c.maxPool());
        }
        if (c.minIdle() != null && c.minIdle() < 0) {
            throw new IllegalStateException("DB_POOL_MIN_IDLE must not be negative, got " + c.minIdle());
        }
        if (c.maxPool() != null && c.minIdle() != null && c.minIdle() > c.maxPool()) {
            throw new IllegalStateException(
                    "DB_POOL_MIN_IDLE (" + c.minIdle() + ") must not exceed DB_POOL_MAX (" + c.maxPool() + ")");
        }
        requirePositive("DB_CONNECTION_TIMEOUT_MS", c.connectionTimeout());
        requirePositive("DB_VALIDATION_TIMEOUT_MS", c.validationTimeout());
        requirePositive("DB_IDLE_TIMEOUT_MS", c.idleTimeout());
        requirePositive("DB_MAX_LIFETIME_MS", c.maxLifetime());
        if (c.connectionTimeout() != null && c.validationTimeout() != null
                && c.validationTimeout() >= c.connectionTimeout()) {
            throw new IllegalStateException(
                    "DB_VALIDATION_TIMEOUT_MS (" + c.validationTimeout()
                            + ") must be lower than DB_CONNECTION_TIMEOUT_MS (" + c.connectionTimeout() + ")");
        }
        if (c.idleTimeout() != null && c.maxLifetime() != null && c.idleTimeout() > c.maxLifetime()) {
            throw new IllegalStateException(
                    "DB_IDLE_TIMEOUT_MS (" + c.idleTimeout()
                            + ") must not exceed DB_MAX_LIFETIME_MS (" + c.maxLifetime() + ")");
        }
        if (c.keepaliveTime() != null && c.keepaliveTime() < 0) {
            throw new IllegalStateException("DB_KEEPALIVE_MS must not be negative, got " + c.keepaliveTime());
        }
        if (c.keepaliveTime() != null && c.keepaliveTime() > 0
                && c.maxLifetime() != null && c.keepaliveTime() >= c.maxLifetime()) {
            throw new IllegalStateException(
                    "DB_KEEPALIVE_MS (" + c.keepaliveTime()
                            + ") must be lower than DB_MAX_LIFETIME_MS (" + c.maxLifetime() + ")");
        }
        if (c.leakDetectionThreshold() != null && c.leakDetectionThreshold() != 0
                && c.leakDetectionThreshold() < 2000) {
            throw new IllegalStateException(
                    "DB_LEAK_DETECTION_MS must be 0 (disabled) or at least 2000, got "
                            + c.leakDetectionThreshold());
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

    /** Explicit host port from a JDBC URL, or {@code null} (e.g. Unix socket). */
    static Integer hostPort(String url) {
        if (url == null) {
            return null;
        }
        Matcher m = HOST_PORT.matcher(url);
        return m.find() ? Integer.valueOf(m.group(1)) : null;
    }
}
