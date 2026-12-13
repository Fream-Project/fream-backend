package org.fream.api;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Plugin API stays free of server internals, everything in it is a promise to plugins
 * Compiler already stops server classes, this guards library types and naming
 */
class PluginApiBoundaryTest {

    private static final Path SOURCES = Path.of("src/main/java");
    private static final Pattern IMPORT = Pattern.compile("^import (?:static )?([\\w.]+)(?:\\.\\*)?;", Pattern.MULTILINE);

    /**
     * Helper Method: Java sources of the plugin API
     * @return List of source files
     */
    private static List<Path> sources() throws IOException {
        try (Stream<Path> files = Files.walk(SOURCES)) {
            return files.filter(p -> p.toString().endsWith(".java")).toList();
        }
    }

    /**
     * Only JDK, Jackson annotations and own types are imported
     */
    @Test
    void onlyJdkJacksonAnnotationsAndOwnTypesAreImported() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path file : sources()) {
            Matcher matcher = IMPORT.matcher(Files.readString(file));
            while (matcher.find()) {
                String imported = matcher.group(1);
                boolean allowed = imported.startsWith("java.")
                        || imported.startsWith("org.fream.")
                        || imported.startsWith("com.fasterxml.jackson.annotation.");
                if (!allowed) {
                    violations.add(SOURCES.relativize(file) + ": " + imported);
                }
            }
        }
        assertEquals(List.of(), violations);
    }

    /**
     * No persistence or web annotations and no server class names in code
     */
    @Test
    void noPersistenceOrWebAnnotationsAndNoServerClassNames() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path file : sources()) {
            String name = file.getFileName().toString();
            // only code counts, docs may show plugin authors how to use Entity
            String code = Files.readString(file).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", "");
            if (name.matches(".*(Entity|Repository|Controller|Converter)\\.java")) {
                violations.add("server class name: " + name);
            }
            for (String annotation : List.of("@Entity", "@Embeddable", "@Table", "@Service", "@Component",
                    "@RestController", "@Getter", "@Setter", "@Data", "@Builder", "@Transactional")) {
                if (Pattern.compile(Pattern.quote(annotation) + "\\b").matcher(code).find()) {
                    violations.add(name + " uses " + annotation);
                }
            }
        }
        assertEquals(List.of(), violations);
    }

    /**
     * Scan finds the sources at all
     */
    @Test
    void theScanSeesTheSources() throws IOException {
        // wrong working directory would let the tests above pass on nothing
        List<Path> files = sources();
        assertFalse(files.isEmpty());
        assertTrue(files.stream().anyMatch(p -> p.endsWith("FileUpload.java")));
    }
}
