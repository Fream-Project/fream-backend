package org.fream.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;

/**
 * Enum columns get a fixed value list that ddl-auto=update never widens
 * A value added to the enum later could not be saved in an existing database
 * Restriction removed, the Java enum itself limits the values
 */
@Slf4j
public final class EnumCheckConstraints {

    private EnumCheckConstraints() {
    }

    /**
     * Makes an enum column accept new values in an existing database
     * H2 stores EnumType.STRING as native ENUM type, Hibernate may add CHECK constraints
     * Column becomes VARCHAR(255) and such constraints are dropped
     * @param jdbc: JdbcTemplate of the database
     * @param table: String table name
     * @param column: String column name
     */
    public static void widen(JdbcTemplate jdbc, String table, String column) {
        try {
            List<String> types = jdbc.queryForList(
                    "SELECT DATA_TYPE FROM INFORMATION_SCHEMA.COLUMNS WHERE UPPER(TABLE_NAME) = ? AND UPPER(COLUMN_NAME) = ?",
                    String.class, table.toUpperCase(), column.toUpperCase());
            if (!types.isEmpty() && "ENUM".equalsIgnoreCase(types.getFirst())) {
                jdbc.execute("ALTER TABLE " + table + " ALTER COLUMN " + column + " SET DATA TYPE VARCHAR(255)");
                log.info("Converted {}.{} from ENUM to VARCHAR (new enum values)", table, column);
            }
        } catch (Exception e) {
            log.warn("Could not check type of {}.{}: {}", table, column, e.getMessage());
        }
        drop(jdbc, table, column);
    }

    /**
     * Drops every CHECK constraint of the table that mentions the column, H2 information schema
     * @param jdbc: JdbcTemplate of the database
     * @param table: String table name
     * @param column: String column name
     */
    public static void drop(JdbcTemplate jdbc, String table, String column) {
        try {
            List<String> names = jdbc.queryForList(
                    "SELECT tc.CONSTRAINT_NAME FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS tc "
                            + "JOIN INFORMATION_SCHEMA.CHECK_CONSTRAINTS cc "
                            + "ON tc.CONSTRAINT_NAME = cc.CONSTRAINT_NAME AND tc.CONSTRAINT_SCHEMA = cc.CONSTRAINT_SCHEMA "
                            + "WHERE UPPER(tc.TABLE_NAME) = ? AND tc.CONSTRAINT_TYPE = 'CHECK' "
                            + "AND UPPER(cc.CHECK_CLAUSE) LIKE ?",
                    String.class, table.toUpperCase(), "%" + column.toUpperCase() + "%");
            for (String name : names) {
                jdbc.execute("ALTER TABLE " + table + " DROP CONSTRAINT \"" + name + "\"");
                log.info("Dropped stale CHECK constraint {} on {}.{}", name, table, column);
            }
        } catch (Exception e) {
            log.warn("Could not check {}.{} constraints: {}", table, column, e.getMessage());
        }
    }
}
