package org.fream.plugin.data;

import org.fream.plugin.launch.PluginDirectory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of PluginBackupService
 */
class PluginBackupServiceTest {

    @TempDir
    Path tmp;

    /**
     * Helper Method: Backup service for a database URL
     * @param url: String JDBC URL
     * @return PluginBackupService service
     */
    private PluginBackupService service(String url) {
        DriverManagerDataSource ds = new DriverManagerDataSource(url, "sa", "");
        DataSourceProperties props = new DataSourceProperties();
        props.setUrl(url);
        return new PluginBackupService(ds, props);
    }

    /**
     * Helper Method: Backup files
     * @return List of files
     */
    private List<Path> backups() throws IOException {
        try (Stream<Path> files = Files.list(tmp.resolve("plugins/backups"))) {
            return files.sorted().toList();
        }
    }

    /**
     * File database is backed up as zip and only the newest ten are kept
     */
    @Test
    void fileDatabaseIsBackedUpAsZipAndOnlyTheNewestTenAreKept() throws Exception {
        PluginBackupService service = service("jdbc:h2:file:" + tmp.resolve("db/x") + ";DB_CLOSE_DELAY=-1");
        PluginDirectory dir = new PluginDirectory(tmp.resolve("plugins"));
        for (int i = 0; i < 12; i++) {
            service.backup(dir, "plugin " + i + " / ../evil");
        }
        List<Path> files = backups();
        assertEquals(PluginBackupService.KEEP, files.size(), "several backups in one second do not overwrite each other: " + files);
        List<String> names = files.stream().map(f -> f.getFileName().toString()).toList();
        assertTrue(names.stream().anyMatch(n -> n.contains("before_plugin_11_")), "the newest is kept: " + names);
        assertTrue(names.stream().noneMatch(n -> n.contains("before_plugin_0_") || n.contains("before_plugin_1_")), "the oldest are gone: " + names);
        assertTrue(names.stream().allMatch(n -> n.endsWith(".zip")));
        Path newest = files.stream().filter(f -> f.getFileName().toString().contains("before_plugin_11_")).findFirst().orElseThrow();
        assertTrue(files.stream().allMatch(f -> f.getParent().equals(tmp.resolve("plugins/backups"))), "nothing outside");
        try (ZipFile zip = new ZipFile(newest.toFile())) {
            assertTrue(zip.size() > 0);
        }
    }

    /**
     * In memory database falls back to an SQL script
     */
    @Test
    void inMemoryDatabaseFallsBackToAnSqlScript() throws Exception {
        PluginBackupService service = service("jdbc:h2:mem:backup-test;DB_CLOSE_DELAY=-1");
        Path file = service.backup(new PluginDirectory(tmp.resolve("plugins")), "x");
        assertTrue(file.getFileName().toString().endsWith(".sql.zip"), file.toString());
    }

    /**
     * Unreachable database is an error
     */
    @Test
    void unreachableDatabaseIsAnError() {
        PluginBackupService service = service("jdbc:h2:tcp://127.0.0.1:1/nothing");
        assertThrows(IOException.class, () -> service.backup(new PluginDirectory(tmp.resolve("plugins")), "x"));
    }
}
