package org.fream.mediamanagement;

import org.fream.config.EnumCheckConstraints;
import org.springframework.boot.CommandLineRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * New {@link MediaCategory} / {@link MediaType} values must be storable in existing databases
 */
@Component
public class MediaSchemaMigration implements CommandLineRunner {

    private final JdbcTemplate jdbcTemplate;

    public MediaSchemaMigration(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Widens the enum columns of media on start
     * @param args: String array program arguments
     */
    @Override
    public void run(String... args) {
        EnumCheckConstraints.widen(jdbcTemplate, "media", "category");
        EnumCheckConstraints.widen(jdbcTemplate, "media", "media_type");
    }
}
