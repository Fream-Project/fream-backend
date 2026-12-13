package org.fream.plugin.launch;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The plugin folder: plugins/ in the working directory, next to data/, or the folder in the
 * environment variable FREAM_PLUGINS_DIR / system property fream.plugins.dir
 * <pre>
 * plugins/
 *   staging/            new or updated plugin jars, + .sig are put here, taken over on the next start
 *   installed/&lt;id&gt;/     the plugins in use, one jar per plugin
 *   trusted-keys/       public keys whose signatures are trusted, &lt;name&gt;.pub
 *   state.json          what the last start decided, signatures, confirmations, problems
 * </pre>
 */
public record PluginDirectory(Path root) {

    public static final String ENV = "FREAM_PLUGINS_DIR";
    public static final String PROPERTY = "fream.plugins.dir";

    /**
     * Plugin folder from system property or default
     * @return PluginDirectory
     */
    public static PluginDirectory fromEnvironment() {
        String configured = System.getProperty(PROPERTY);
        if (configured == null || configured.isBlank()) {
            configured = System.getenv(ENV);
        }
        return new PluginDirectory(Path.of(configured == null || configured.isBlank() ? "plugins" : configured)
                .toAbsolutePath().normalize());
    }

    /**
     * Folder of uploaded jars
     * @return Path
     */
    public Path staging() {
        return root.resolve("staging");
    }

    /**
     * Folder of installed jars
     * @return Path
     */
    public Path installed() {
        return root.resolve("installed");
    }

    /**
     * Folder of trusted signing keys
     * @return Path
     */
    public Path trustedKeys() {
        return root.resolve("trusted-keys");
    }

    /**
     * File of the launch state
     * @return Path
     */
    public Path stateFile() {
        return root.resolve("state.json");
    }

    /**
     * Creates all folders
     * @throws IOException not creatable
     */
    public void create() throws IOException {
        Files.createDirectories(staging());
        Files.createDirectories(installed());
        Files.createDirectories(trustedKeys());
    }
}
