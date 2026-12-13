package org.fream.plugin;

import org.fream.plugin.client.ClientManifest;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Every plugin repository cloned next to fream-backend, fream-plugin-*, fream-example-* and built there passes the
 * checks the server runs on a jar: a valid manifest and, for a client part, a valid plugin.json, plugins that are not
 * built or not cloned are skipped
 */
class RepositoryPluginsTest {

    /**
     * The folder that holds fream-backend and the plugin repositories, seen from fream-backend/fream-server
     */
    private static final Path PLUGINS = Path.of("..", "..");

    /**
     * Every plugin of the repository builds and passes the checks
     * @return Stream one test per plugin
     */
    @TestFactory
    Stream<DynamicTest> everyPluginOfTheRepositoryIsValid() throws Exception {
        List<Path> built = new ArrayList<>();
        try (Stream<Path> repos = Files.list(PLUGINS)) {
            repos.filter(p -> p.getFileName().toString().startsWith("fream-"))
                    .map(p -> p.resolve("target").resolve("classes"))
                    .filter(p -> Files.exists(p.resolve(PluginManifest.FILE_NAME)))
                    .sorted()
                    .forEach(built::add);
        }
        Assumptions.assumeFalse(built.isEmpty(), "no plugin is built");
        return built.stream().map(classes -> DynamicTest.dynamicTest(PLUGINS.relativize(classes.getParent().getParent()).toString(), () -> {
            PluginManifest manifest;
            try (InputStream in = Files.newInputStream(classes.resolve(PluginManifest.FILE_NAME))) {
                manifest = PluginManifest.read(in);
            }
            assertTrue(manifest.id().matches("[a-z0-9][a-z0-9-]{1,39}"), "id " + manifest.id());
            assertTrue(!manifest.version().contains("@"), "Maven filled in the version");
            if (Files.isDirectory(classes.resolve("fream-client"))) {
                List<String> problems = new ArrayList<>();
                ClientManifest client = ClientManifest.read(classes, problems, ClientManifest.Limits.DEFAULT);
                assertEquals(List.of(), problems, "plugin.json of " + manifest.id());
                assertTrue(client != null);
            }
        }));
    }
}
