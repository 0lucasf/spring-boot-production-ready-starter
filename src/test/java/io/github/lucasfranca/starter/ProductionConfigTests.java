package io.github.lucasfranca.starter;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Validates the production {@code application.properties} directly (the file
 * shipped in the jar), not only the test-profile overrides. If someone
 * weakens a production default, this test fails.
 */
class ProductionConfigTests {

    private Properties productionProperties() throws IOException {
        Path file = Path.of("src/main/resources/application.properties");
        assertThat(file).exists();
        Properties properties = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            properties.load(in);
        }
        return properties;
    }

    @Test
    void passwordHasNoDefault() throws IOException {
        assertThat(productionProperties().getProperty("spring.datasource.password"))
                .isEqualTo("${DB_PASSWORD}");
    }

    @Test
    void onlyHealthActuatorEndpointIsExposedWithoutDetails() throws IOException {
        Properties p = productionProperties();
        assertThat(p.getProperty("management.endpoints.web.exposure.include")).isEqualTo("health");
        assertThat(p.getProperty("management.endpoint.health.show-details")).isEqualTo("never");
        assertThat(p.getProperty("management.endpoint.health.show-components")).isEqualTo("never");
        assertThat(p.getProperty("management.endpoint.health.probes.enabled")).isEqualTo("true");
        assertThat(p.getProperty("management.endpoint.health.group.readiness.include"))
                .contains("db");
        assertThat(p.getProperty("management.endpoint.health.group.liveness.include"))
                .doesNotContain("db");
    }

    @Test
    void gracefulShutdownAndStructuredLoggingAreConfigured() throws IOException {
        Properties p = productionProperties();
        assertThat(p.getProperty("server.shutdown")).isEqualTo("graceful");
        assertThat(p.getProperty("spring.lifecycle.timeout-per-shutdown-phase")).isNotBlank();
        assertThat(p.getProperty("logging.structured.format.console")).isEqualTo("ecs");
    }

    @Test
    void errorResponsesAndLeastPrivilegeDefaultsHold() throws IOException {
        Properties p = productionProperties();
        assertThat(p.getProperty("server.error.include-message")).isEqualTo("never");
        assertThat(p.getProperty("server.error.include-stacktrace")).isEqualTo("never");
        assertThat(p.getProperty("server.error.include-exception")).isEqualTo("false");
        assertThat(p.getProperty("spring.datasource.username")).contains("app_runtime");
        assertThat(p.getProperty("spring.flyway.user")).contains("FLYWAY_USERNAME");
        // Java migration (revokes runtime access to flyway_schema_history)
        // must stay on the Flyway classpath next to the SQL migrations.
        assertThat(p.getProperty("spring.flyway.locations"))
                .contains("classpath:db/migration")
                .contains("io/github/lucasfranca/starter/db/migration");
        assertThat(p.getProperty("spring.datasource.hikari.connection-init-sql"))
                .contains("statement_timeout").contains("lock_timeout");
        assertThat(p.getProperty("spring.jpa.show-sql")).isEqualTo("false");
    }

    @Test
    void schemaSafetyDefaultsHold() throws IOException {
        Properties p = productionProperties();
        assertThat(p.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
        assertThat(p.getProperty("spring.jpa.open-in-view")).isEqualTo("false");
        assertThat(p.getProperty("spring.flyway.clean-disabled")).isEqualTo("true");
    }
}
