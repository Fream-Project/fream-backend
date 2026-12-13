package org.fream.plugin;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.TreeSet;

/**
 * File fream-plugin.properties at the root of a plugin jar
 * What the server must know before it loads the code, to decide whether to load it at all
 * Id and version must match the PluginDescriptor
 * <pre>
 * id=steam-shop
 * name=Steam Shop
 * version=1.0.0
 * requiredApi=&gt;=0.1.0 &lt;0.2.0
 * requiredBackend=&gt;=0.7.0
 * requiredClient=&gt;=0.7.0
 * dependency.other-plugin=&gt;=1.0.0
 * optionalDependency.extra=
 * </pre>
 */
public record PluginManifest(String id, String name, String version, String requiredApi, String requiredBackend,
                             String requiredClient, List<PluginDependency> dependencies, String type,
                             boolean clientRequired) {

    /**
     * Name of the manifest file
     */
    public static final String FILE_NAME = "fream-plugin.properties";
    /**
     * Jar without server code, only a client part in fream-client/plugin.json
     */
    public static final String TYPE_CLIENT = "client";
    /**
     * Jar with server code
     */
    public static final String TYPE_SERVER = "server";

    /**
     * Copies dependencies, default type server
     */
    public PluginManifest {
        dependencies = dependencies == null ? List.of() : List.copyOf(dependencies);
        type = type == null || type.isBlank() ? TYPE_SERVER : type;
    }

    /**
     * Jar has only a client part
     * @return true for type client
     */
    public boolean clientOnly() {
        return TYPE_CLIENT.equals(type);
    }

    /**
     * Reads a manifest in UTF-8, missing fields stay null, checks are the server's job
     * @param in: InputStream of the properties file
     * @return PluginManifest read
     */
    public static PluginManifest read(InputStream in) throws IOException {
        Properties p = new Properties();
        p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        List<PluginDependency> deps = new ArrayList<>();
        for (String key : new TreeSet<>(p.stringPropertyNames())) {
            if (key.startsWith("dependency.")) {
                deps.add(PluginDependency.required(key.substring("dependency.".length()), p.getProperty(key).trim()));
            } else if (key.startsWith("optionalDependency.")) {
                deps.add(PluginDependency.optional(key.substring("optionalDependency.".length()), p.getProperty(key).trim()));
            }
        }
        return new PluginManifest(trim(p.getProperty("id")), trim(p.getProperty("name")), trim(p.getProperty("version")),
                trim(p.getProperty("requiredApi")), trim(p.getProperty("requiredBackend")),
                trim(p.getProperty("requiredClient")), deps, trim(p.getProperty("type")),
                Boolean.parseBoolean(trim(p.getProperty("clientRequired"))));
    }

    /**
     * Manifest of the jar or class folder the plugin class came from
     * Use it in descriptor so code and manifest cannot differ
     * Not getResource, every plugin jar has this file and the class loader returns the first one
     * @param pluginClass: Class of the plugin
     * @return PluginManifest of its jar
     * @throws IllegalStateException cannot be read
     */
    public static PluginManifest ofJarOf(Class<?> pluginClass) {
        try {
            java.net.URL location = pluginClass.getProtectionDomain().getCodeSource().getLocation();
            java.nio.file.Path path = java.nio.file.Path.of(location.toURI());
            if (java.nio.file.Files.isDirectory(path)) {
                try (InputStream in = java.nio.file.Files.newInputStream(path.resolve(FILE_NAME))) {
                    return read(in);
                }
            }
            try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(path.toFile())) {
                java.util.zip.ZipEntry entry = zip.getEntry(FILE_NAME);
                if (entry == null) {
                    throw new IllegalStateException("No " + FILE_NAME + " in " + path);
                }
                try (InputStream in = zip.getInputStream(entry)) {
                    return read(in);
                }
            }
        } catch (IOException | java.net.URISyntaxException | RuntimeException e) {
            throw new IllegalStateException("Cannot read " + FILE_NAME + " of " + pluginClass.getName() + ": " + e.getMessage(), e);
        }
    }

    /**
     * Manifest as descriptor builder, add permissions, client part, config page and build
     * @return PluginDescriptor.Builder prefilled
     */
    public PluginDescriptor.Builder toDescriptorBuilder() {
        return PluginDescriptor.builder(id, name, version)
                .requiredApi(requiredApi).requiredBackend(requiredBackend).requiredClient(requiredClient)
                .dependencies(dependencies.toArray(PluginDependency[]::new));
    }

    /**
     * Manifest as descriptor for the checks before loading
     * @return PluginDescriptor built
     */
    public PluginDescriptor toDescriptor() {
        return PluginDescriptor.builder(id, name, version)
                .requiredApi(requiredApi).requiredBackend(requiredBackend).requiredClient(requiredClient)
                .dependencies(dependencies.toArray(PluginDependency[]::new))
                .build();
    }

    /**
     * Helper Method: Trims a property
     * @param value: String property value
     * @return String trimmed, null stays null
     */
    private static String trim(String value) {
        return value == null ? null : value.trim();
    }
}
