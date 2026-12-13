package org.fream.testsupport;

import org.fream.plugin.launch.PluginJarBuilder;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Plugin jars for tests that start a real server with plugins, also those of plugin repositories, test jar
 */
public final class PluginJars {

    private PluginJars() {
    }

    /**
     * Packs a folder of classes and resources into a jar, as a plugin build does
     */
    public static Path pack(Path classes, Path jar) throws Exception {
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(jar)); Stream<Path> files = Files.walk(classes)) {
            for (Path p : files.sorted().toList()) {
                if (p.equals(classes)) continue;
                String name = classes.relativize(p).toString().replace(File.separatorChar, '/');
                zip.putNextEntry(new ZipEntry(Files.isDirectory(p) ? name + "/" : name));
                if (!Files.isDirectory(p)) zip.write(Files.readAllBytes(p));
                zip.closeEntry();
            }
        }
        return jar;
    }

    /**
     * A plugin whose only content is a game API provider named FAKE that knows Hades, id 100
     */
    public static Path fakeProvider(Path tmp, Path staging) throws Exception {
        String pkg = "org.fream.plugins.fake_games";
        return new PluginJarBuilder(tmp)
                .resource("fream-plugin.properties", "id=fake-games\nname=Fake games\nversion=1.0.0\nrequiredApi=>=0.2.0\n")
                .source(pkg + ".ThePlugin", PluginJarBuilder.pluginClass(pkg))
                .source(pkg + ".FakeProvider", """
                        package %s;
                        import org.fream.api.dto.GameResultForm;
                        import org.fream.api.game.*;
                        import org.fream.mediamanagement.MediaCategory;
                        import java.util.*;
                        @org.springframework.stereotype.Component
                        public class FakeProvider extends AbstractGameApiProvider {
                            public FakeProvider(org.fream.settings.SettingsServiceInterface s) { super(s); }
                            public String getProviderName() { return "FAKE"; }
                            public void initialize() { }
                            public boolean isInitialized() { return true; }
                            public Set<GameApiCapability> getCapabilities() { return Set.of(GameApiCapability.IDENTIFIER, GameApiCapability.TITLE); }
                            public List<GameResultForm> findGames(String name, int limit) {
                                return name.toLowerCase().contains("had") ? List.of(new GameResultForm("Hades", 100, "c100", 2020, 100)) : List.of();
                            }
                            public ProviderGame getGameDetailsById(String id) {
                                return new ProviderGame() {
                                    public String providerName() { return "FAKE"; }
                                    public String providerGameId() { return id; }
                                    public String title() { return "Hades"; }
                                    public String description() { return ""; }
                                    public int releaseYear() { return 2020; }
                                    public Optional<Double> rating() { return Optional.empty(); }
                                    public Optional<String> coverId() { return Optional.of("c" + id); }
                                    public List<String> artworkIds() { return List.of(); }
                                    public List<String> logoIds() { return List.of(); }
                                    public List<String> screenshotIds() { return List.of(); }
                                    public List<String> trailerIds() { return List.of(); }
                                    public Set<String> genreNames() { return Set.of(); }
                                };
                            }
                            public String buildMediaUrl(String id, MediaCategory category) { return "https://img.example/" + id + ".jpg"; }
                        }
                        """.formatted(pkg))
                .build(staging.resolve("fake-games.jar"));
    }
}
