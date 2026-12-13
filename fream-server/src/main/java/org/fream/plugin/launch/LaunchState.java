package org.fream.plugin.launch;

import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.SerializationFeature;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Content of state.json: the records of the last start and problems with jars in staging
 *
 * @param plugins: Map<String, LaunchRecord> by plugin id
 * @param stagingProblems: Map<String, List<String>> by file name in staging
 * @param warnings: List<String> about the plugin folder as a whole, broken key file, broken state file
 * @param decidedAt: String when the start decided
 * @param pendingRemoval: List<String> plugins an admin uninstalled: removed from installed/ by the next start
 * @param confirmations: Map<String, String> admin confirmations to load a plugin without trusted signature: plugin id
 * -> SHA-256 of exactly the jar confirmed, also for jars still in staging
 */
public record LaunchState(Map<String, LaunchRecord> plugins, Map<String, List<String>> stagingProblems,
                          List<String> warnings, String decidedAt, List<String> pendingRemoval,
                          Map<String, String> confirmations) {

    private static final JsonMapper MAPPER = JsonMapper.builder()
            .enable(SerializationFeature.INDENT_OUTPUT)
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    public LaunchState {
        plugins = plugins == null ? new LinkedHashMap<>() : new LinkedHashMap<>(plugins);
        stagingProblems = stagingProblems == null ? new LinkedHashMap<>() : new LinkedHashMap<>(stagingProblems);
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
        pendingRemoval = pendingRemoval == null ? List.of() : List.copyOf(pendingRemoval);
        confirmations = confirmations == null ? new LinkedHashMap<>() : new LinkedHashMap<>(confirmations);
    }

    /**
     * State before the first start
     * @return LaunchState empty
     */
    public static LaunchState empty() {
        return new LaunchState(null, null, null, null, null, null);
    }

    /**
     * Reads state.json, missing: empty state, unreadable: the file is kept as state.json.broken-<time> and an
     * empty state with a warning is returned, confirmations of unsigned plugins are lost then, nothing else
     */
    public static LaunchState read(Path file) {
        if (!Files.exists(file)) {
            return empty();
        }
        try {
            return MAPPER.readValue(file.toFile(), LaunchState.class);
        } catch (RuntimeException e) {
            // Jackson 3 reports unreadable files and broken JSON as unchecked JacksonException
            String backup = file.getFileName() + ".broken-" + Instant.now().toString().replace(':', '-');
            try {
                Files.move(file, file.resolveSibling(backup), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) {
                // keep going with an empty state
            }
            return new LaunchState(null, null, List.of("state.json was unreadable (kept as " + backup + "): " + e.getMessage()), null, null, null);
        }
    }

    /**
     * Writes atomically, temp file + move, so a crash never leaves half a file
     */
    public void write(Path file) throws IOException {
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        MAPPER.writeValue(temp.toFile(), this);
        try {
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
