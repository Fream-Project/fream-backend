package org.fream.plugin.launch;

import org.fream.plugin.PluginApi;
import org.fream.plugin.SemVer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Properties;

/**
 * Runs the {@link PluginLauncher} before Spring and builds the class loader with the allowed plugin jars, a problem
 * with the plugin folder never stops the server: it then starts without plugins
 */
public final class PluginBootstrap {

    private static final Logger log = LoggerFactory.getLogger(PluginBootstrap.class);

    /**
     * Outcome of the start, registered as a bean
     * @param directory: PluginDirectory plugin folder
     * @param result: Result decision of the launcher, null if it failed
     * @param error: String why it failed, null if it did not
     */
    public record Launch(PluginDirectory directory, PluginLauncher.Result result, String error, ClassLoader classLoader) {
    }

    private PluginBootstrap() {
    }

    /**
     * Checks and loads the plugin jars before Spring starts
     * @param directory: PluginDirectory
     * @param parent: ClassLoader of the server
     * @return Launch with class loader and result
     */
    public static Launch launch(PluginDirectory directory, ClassLoader parent) {
        try {
            PluginLauncher.Result result = PluginLauncher.prepare(directory, SemVer.parse(PluginApi.VERSION),
                    backendVersion(parent), false);
            List<URL> urls = new ArrayList<>();
            for (Path jar : result.jars()) {
                urls.add(jar.toUri().toURL());
            }
            result.state().plugins().values().forEach(r -> {
                if (r.loaded()) {
                    log.info("[Plugins] loading {} {} ({})", r.id(), r.version(), r.signature());
                } else {
                    log.warn("[Plugins] not loading {} {}: {}", r.id(), r.version(), r.problems());
                }
                r.warnings().forEach(w -> log.warn("[Plugins] {}: {}", r.id(), w));
            });
            result.state().stagingProblems().forEach((file, problems) -> log.warn("[Plugins] staging/{}: {}", file, problems));
            result.state().warnings().forEach(w -> log.warn("[Plugins] {}", w));
            ClassLoader loader = urls.isEmpty() ? parent
                    : new URLClassLoader("fream-plugins", urls.toArray(URL[]::new), parent);
            return new Launch(directory, result, null, loader);
        } catch (IOException | RuntimeException e) {
            log.error("[Plugins] plugin folder {} could not be prepared, starting without plugins", directory.root(), e);
            return new Launch(directory, null, String.valueOf(e), parent);
        }
    }

    /**
     * Safe mode: nothing is loaded, the state of the plugin folder is not touched
     */
    public static Launch withoutPlugins(PluginDirectory directory, ClassLoader parent) {
        return new Launch(directory, null, "Started without plugins (safe mode after a failed restart)", parent);
    }

    /**
     * Version of this backend from the Maven build info, empty when started without it
     */
    public static Optional<SemVer> backendVersion(ClassLoader loader) {
        try (InputStream in = loader.getResourceAsStream("META-INF/build-info.properties")) {
            if (in == null) {
                return Optional.empty();
            }
            Properties p = new Properties();
            p.load(in);
            return Optional.of(SemVer.parse(p.getProperty("build.version")));
        } catch (IOException | RuntimeException e) {
            return Optional.empty();
        }
    }
}
