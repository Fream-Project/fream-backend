package org.fream.plugin.data;

import org.fream.plugin.launch.PluginDirectory;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Database backup before plugins are installed or updated, their migrations change the database. H2: {@code BACKUP
 * TO}, zip, PostgreSQL: pg_dump if it is installed, kept in plugins/backups/, the newest
 * {@value #KEEP} only
 */
@Slf4j
@Service
public class PluginBackupService {

    static final int KEEP = 10;
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss-SSSSSS");

    private final DataSource dataSource;
    private final DataSourceProperties properties;

    public PluginBackupService(DataSource dataSource, DataSourceProperties properties) {
        this.dataSource = dataSource;
        this.properties = properties;
    }

    /**
     * @param reason: String short text for the file name, e.g. the plugin ids
     * @return the backup file
     * @throws IOException if no backup could be made, unknown database, pg_dump missing or failed
     */
    public Path backup(PluginDirectory directory, String reason) throws IOException {
        Path folder = directory.root().resolve("backups");
        Files.createDirectories(folder);
        String safeReason = reason.replaceAll("[^A-Za-z0-9_-]", "_");
        if (safeReason.length() > 60) safeReason = safeReason.substring(0, 60);
        String base = LocalDateTime.now().format(STAMP) + "_before_" + safeReason;
        for (int n = 2; exists(folder, base); n++) {
            base = LocalDateTime.now().format(STAMP) + "-" + n + "_before_" + safeReason;
        }
        String product;
        try (Connection c = dataSource.getConnection()) {
            product = c.getMetaData().getDatabaseProductName();
        } catch (SQLException e) {
            throw new IOException("Database not reachable: " + e.getMessage(), e);
        }
        Path file;
        if ("H2".equalsIgnoreCase(product)) {
            file = folder.resolve(base + ".zip");
            try (Connection c = dataSource.getConnection(); Statement s = c.createStatement()) {
                s.execute("BACKUP TO '" + file.toAbsolutePath().toString().replace("'", "''") + "'");
            } catch (SQLException e) {
                // In-memory databases, tests cannot be backed up this way: SCRIPT gives the SQL instead
                try (Connection c = dataSource.getConnection(); Statement s = c.createStatement()) {
                    file = folder.resolve(base + ".sql.zip");
                    s.execute("SCRIPT TO '" + file.toAbsolutePath().toString().replace("'", "''") + "' COMPRESSION ZIP");
                } catch (SQLException e2) {
                    throw new IOException("H2 backup failed: " + e2.getMessage(), e2);
                }
            }
        } else if (product.toLowerCase().contains("postgres")) {
            file = folder.resolve(base + ".sql");
            pgDump(file);
        } else {
            throw new IOException("No backup for database " + product);
        }
        prune(folder);
        log.info("[Plugins] database backed up to {}", file);
        return file;
    }

    /**
     * Helper Method: Dumps the database with pg_dump
     * @param file: Path target
     * @throws IOException dump failed
     */
    private void pgDump(Path file) throws IOException {
        String url = properties.getUrl();
        if (url == null || !url.startsWith("jdbc:postgresql://")) {
            throw new IOException("Unsupported PostgreSQL URL for pg_dump: " + url);
        }
        String uri = "postgresql://" + url.substring("jdbc:postgresql://".length());
        List<String> command = new ArrayList<>(List.of("pg_dump", "--file=" + file, "--dbname=" + uri));
        if (properties.getUsername() != null && !properties.getUsername().isBlank()) {
            command.add("--username=" + properties.getUsername());
        }
        ProcessBuilder pb = new ProcessBuilder(command).redirectErrorStream(true);
        if (properties.getPassword() != null) {
            pb.environment().put("PGPASSWORD", properties.getPassword());
        }
        try {
            Process process = pb.start();
            String output = new String(process.getInputStream().readAllBytes());
            if (!process.waitFor(10, TimeUnit.MINUTES) || process.exitValue() != 0) {
                throw new IOException("pg_dump failed: " + output);
            }
        } catch (IOException e) {
            throw new IOException("pg_dump not available or failed: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("pg_dump interrupted", e);
        }
    }

    /**
     * Helper Method: File with a base name exists in a folder
     * @param folder: Path
     * @param base: String name without extension
     * @return true if found
     */
    private static boolean exists(Path folder, String base) throws IOException {
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(folder, base + ".*")) {
            return stream.iterator().hasNext();
        }
    }

    /**
     * Keeps the newest {@value #KEEP}, by time written, then name
     */
    private static void prune(Path folder) throws IOException {
        List<Path> files = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(folder)) {
            stream.forEach(files::add);
        }
        Comparator<Path> newestFirst = Comparator.comparing((Path p) -> {
            try {
                return Files.getLastModifiedTime(p);
            } catch (IOException e) {
                return java.nio.file.attribute.FileTime.fromMillis(0);
            }
        }).thenComparing(p -> p.getFileName().toString()).reversed();
        files.sort(newestFirst);
        for (int i = KEEP; i < files.size(); i++) {
            Files.deleteIfExists(files.get(i));
        }
    }
}
