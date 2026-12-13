package org.fream.plugin.launch;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Test helper: compiles plugin sources against the test classpath and packs a jar like Maven does
 */
public final class PluginJarBuilder {

    private final Path work;
    private final Map<String, String> sources = new LinkedHashMap<>();
    private final Map<String, String> resources = new LinkedHashMap<>();

    public PluginJarBuilder(Path work) {
        this.work = work;
    }

    /**
     * @param className: String fully qualified
     */
    public PluginJarBuilder source(String className, String code) {
        sources.put(className, code);
        return this;
    }

    /**
     * Adds a file to the jar
     * @param path: String path in the jar
     * @param content: String text
     * @return PluginJarBuilder this builder
     */
    public PluginJarBuilder resource(String path, String content) {
        resources.put(path, content);
        return this;
    }

    /**
     * Adds fream-plugin.properties
     * @param id: String plugin id
     * @param version: String version
     * @return PluginJarBuilder this builder
     */
    public PluginJarBuilder manifest(String id, String version) {
        return resource("fream-plugin.properties", "id=" + id + "\nname=" + id + "\nversion=" + version + "\nrequiredApi=>=0.1.0\n");
    }

    /**
     * Classpath of the tests for the compiler
     * @return String classpath
     */
    public static String testClasspath() {
        String surefire = System.getProperty("surefire.test.class.path");
        return surefire != null && !surefire.isBlank() ? surefire : System.getProperty("java.class.path");
    }

    /**
     * Compiles the sources and writes the jar
     * @param jar: Path target file
     * @return Path jar
     */
    public Path build(Path jar) throws IOException {
        Path src = Files.createTempDirectory(work, "src");
        Path classes = Files.createTempDirectory(work, "classes");
        // -parameters: Spring needs the parameter names, @RequestParam without a name, Maven with the Spring Boot parent sets it
        List<String> args = new ArrayList<>(List.of("-proc:none", "-parameters", "-classpath", testClasspath(), "-d", classes.toString()));
        for (Map.Entry<String, String> e : sources.entrySet()) {
            Path file = src.resolve(e.getKey().replace('.', '/') + ".java");
            Files.createDirectories(file.getParent());
            Files.writeString(file, e.getValue());
            args.add(file.toString());
        }
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        // client-only plugins have no sources at all
        if (!sources.isEmpty() && compiler.run(null, null, null, args.toArray(String[]::new)) != 0) {
            throw new IllegalStateException("plugin sources do not compile");
        }
        for (Map.Entry<String, String> e : resources.entrySet()) {
            Path file = classes.resolve(e.getKey());
            Files.createDirectories(file.getParent());
            Files.writeString(file, e.getValue(), StandardCharsets.UTF_8);
        }
        Files.createDirectories(jar.getParent());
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
     * A plugin class whose descriptor comes from the jar's manifest
     */
    public static String pluginClass(String pkg) {
        return """
                package %s;
                @org.springframework.stereotype.Component
                public class ThePlugin implements org.fream.plugin.FreamPlugin {
                    private final org.fream.plugin.PluginDescriptor d =
                            org.fream.plugin.PluginManifest.ofJarOf(ThePlugin.class).toDescriptor();
                    public org.fream.plugin.PluginDescriptor descriptor() { return d; }
                }
                """.formatted(pkg);
    }
}
