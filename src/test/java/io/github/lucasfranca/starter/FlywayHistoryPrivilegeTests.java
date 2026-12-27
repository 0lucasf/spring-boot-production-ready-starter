package io.github.lucasfranca.starter;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariables;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Least privilege on {@code flyway_schema_history} against a real
 * PostgreSQL with split roles ({@code app_migrator} owns the schema,
 * {@code app_runtime} has DML only via default privileges).
 *
 * <p>Opt-in by environment, because the fast H2 suite and the single-user
 * {@code pgtest} stack have no split roles to revoke from: set
 * {@code HISTORY_PRIVILEGE_TEST_MIGRATOR_URL} /
 * {@code HISTORY_PRIVILEGE_TEST_RUNTIME_URL} (JDBC URLs for the same
 * database) plus the matching {@code *_PASSWORD} variables. The CI Docker
 * job sets them against the Compose stack after the application has
 * started; locally they can point at a disposable split-role database.
 * When unset the test is reported as skipped, never as passed.
 *
 * <p>The test first runs Flyway as the migrator (a no-op when everything
 * is already applied, the real V1+V2 on a fresh database, and V2 alone on
 * a pre-V2 database), then proves the runtime role cannot read or write
 * the migration history while its DML on application tables — including
 * a table created after the migrations — keeps working.
 */
@EnabledIfEnvironmentVariables({
        @EnabledIfEnvironmentVariable(named = "HISTORY_PRIVILEGE_TEST_MIGRATOR_URL", matches = ".+"),
        @EnabledIfEnvironmentVariable(named = "HISTORY_PRIVILEGE_TEST_RUNTIME_URL", matches = ".+")
})
class FlywayHistoryPrivilegeTests {

    private static String env(String name) {
        String value = System.getenv(name);
        assertThat(value).as(name + " must be set").isNotBlank();
        return value;
    }

    @Test
    void runtimeHasNoAccessToFlywayHistoryButKeepsApplicationDml() throws Exception {
        String migratorUrl = env("HISTORY_PRIVILEGE_TEST_MIGRATOR_URL");
        String runtimeUrl = env("HISTORY_PRIVILEGE_TEST_RUNTIME_URL");
        String migratorPassword = env("HISTORY_PRIVILEGE_TEST_MIGRATOR_PASSWORD");
        String runtimePassword = env("HISTORY_PRIVILEGE_TEST_RUNTIME_PASSWORD");

        // Flyway as the migrator must keep working: fresh database applies
        // V1+V2, existing database applies only the pending V2, an
        // up-to-date database validates with nothing to do.
        var result = Flyway.configure()
                .dataSource(migratorUrl, "app_migrator", migratorPassword)
                .locations("classpath:db/migration",
                        "classpath:io/github/lucasfranca/starter/db/migration")
                .load()
                .migrate();
        assertThat(result.success).isTrue();

        try (Connection migrator = DriverManager.getConnection(
                migratorUrl, "app_migrator", migratorPassword);
             Connection runtime = DriverManager.getConnection(
                     runtimeUrl, "app_runtime", runtimePassword)) {

            // History is intact and readable by its owner, V2 included.
            List<String> versions = new ArrayList<>();
            try (Statement st = migrator.createStatement();
                 var rs = st.executeQuery(
                         "select version from flyway_schema_history"
                                 + " where version is not null order by installed_rank")) {
                while (rs.next()) {
                    versions.add(rs.getString(1));
                }
            }
            assertThat(versions).contains("1", "2");

            // Privilege matrix: not a single table privilege for runtime.
            try (Statement st = migrator.createStatement();
                 var rs = st.executeQuery(
                         "select has_table_privilege('app_runtime',"
                                 + " 'flyway_schema_history',"
                                 + " 'SELECT,INSERT,UPDATE,DELETE,TRUNCATE,REFERENCES,TRIGGER')")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getBoolean(1)).isFalse();
            }

            // Negative tests: every way of touching the history is denied
            // with insufficient_privilege (42501), not some other error.
            for (String sql : List.of(
                    "select count(*) from flyway_schema_history",
                    "insert into flyway_schema_history default values",
                    "update flyway_schema_history set success = true",
                    "delete from flyway_schema_history",
                    "truncate flyway_schema_history")) {
                assertThatThrownBy(() -> {
                    try (Statement st = runtime.createStatement()) {
                        st.execute(sql);
                    }
                }).as(sql)
                        .isInstanceOf(SQLException.class)
                        .extracting(e -> ((SQLException) e).getSQLState())
                        .isEqualTo("42501");
            }

            // Runtime DML on application tables is untouched.
            try (Statement st = runtime.createStatement()) {
                st.executeUpdate("insert into sample_record (name)"
                        + " values ('history-privilege-probe')");
                st.executeUpdate("delete from sample_record"
                        + " where name = 'history-privilege-probe'");
            }

            // A table created by the migrator after V2 still receives
            // runtime DML through default privileges: only the history
            // table is carved out, future application tables are not.
            try (Statement st = migrator.createStatement()) {
                st.execute("create table history_privilege_future_probe (id int)");
            }
            try {
                try (Statement st = runtime.createStatement()) {
                    st.executeUpdate("insert into history_privilege_future_probe values (1)");
                    st.executeUpdate("delete from history_privilege_future_probe");
                }
            } finally {
                try (Statement st = migrator.createStatement()) {
                    st.execute("drop table history_privilege_future_probe");
                }
            }
        }
    }
}
