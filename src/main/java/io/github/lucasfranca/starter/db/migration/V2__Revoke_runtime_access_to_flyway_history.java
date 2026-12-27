package io.github.lucasfranca.starter.db.migration;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * Least privilege for the migration history itself.
 *
 * <p>The Compose bootstrap grants {@code app_runtime} DML on every future
 * table created by {@code app_migrator} (default privileges), which also
 * covers {@code flyway_schema_history}: without this migration the runtime
 * role could select, insert, update or delete migration history rows and
 * break Flyway's record of what was applied. Default privileges cannot
 * exclude a single table, so every privilege is revoked here, right after
 * Flyway has created the history table. On a fresh database this runs in
 * the same first startup; on an existing database it runs on the next
 * startup and removes the already-granted access. The history table itself
 * is never recreated afterwards (Flyway {@code clean} is disabled), so the
 * default-privileges grant does not come back, while application tables
 * created by later migrations keep their intended runtime DML.
 *
 * <p>{@code PUBLIC} is revoked as well so the runtime role cannot regain
 * access through the implicit public grant, and the table is addressed
 * schema-qualified (looked up in the catalog) instead of relying on the
 * migrator's {@code search_path}. The migrator owns the table, so its own
 * access — and therefore Flyway validation and future migrations — is
 * unaffected.
 *
 * <p>No-op where the split roles do not exist: H2 (fast tests) and the
 * single-user {@code pgtest} stack have no {@code app_runtime} role, so
 * there is nothing to revoke. Immutable once released, like any migration.
 */
public class V2__Revoke_runtime_access_to_flyway_history extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        Connection connection = context.getConnection();
        if (!"PostgreSQL".equalsIgnoreCase(connection.getMetaData().getDatabaseProductName())) {
            return;
        }
        try (Statement statement = connection.createStatement()) {
            boolean runtimeRoleExists;
            try (ResultSet rs = statement.executeQuery(
                    "select 1 from pg_roles where rolname = 'app_runtime'")) {
                runtimeRoleExists = rs.next();
            }
            if (!runtimeRoleExists) {
                return;
            }
            List<String> schemas = new ArrayList<>();
            try (ResultSet rs = statement.executeQuery(
                    "select n.nspname from pg_class c"
                            + " join pg_namespace n on n.oid = c.relnamespace"
                            + " where c.relname = 'flyway_schema_history' and c.relkind = 'r'")) {
                while (rs.next()) {
                    schemas.add(rs.getString(1));
                }
            }
            for (String schema : schemas) {
                try {
                    statement.execute("revoke all privileges on table "
                            + quoteIdentifier(schema) + ".flyway_schema_history"
                            + " from app_runtime, public");
                } catch (java.sql.SQLException e) {
                    if ("42501".equals(e.getSQLState())) {
                        // Fail closed with a clear message instead of
                        // starting while the runtime role may still hold
                        // history access we could not revoke (for example
                        // a history table created by a different owner
                        // before the split roles existed).
                        throw new IllegalStateException(
                                "Cannot revoke app_runtime access to "
                                        + schema + ".flyway_schema_history: the migration user"
                                        + " does not own the table. Transfer its ownership to the"
                                        + " migration user (or revoke the privileges manually as"
                                        + " the owner) and restart.", e);
                    }
                    throw e;
                }
            }
        }
    }

    private static String quoteIdentifier(String identifier) {
        return '"' + identifier.replace("\"", "\"\"") + '"';
    }
}
