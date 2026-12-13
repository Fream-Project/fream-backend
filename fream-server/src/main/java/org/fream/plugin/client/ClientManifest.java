package org.fream.plugin.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * The client part of a plugin: fream-client/plugin.json in its jar
 * <pre>
 * {
 *   "level": "sandbox" | "theme" | "ui" | "native",
 *   "title": {"en": "Shop", "de": "Shop"},
 *   "pages": {"page": "page.html", "gamePanel": "game.html", "settings": "settings.html",
 *             "overlay": "overlay.html", "background": "background.html"},
 *   "theme": "theme.css",
 *   "script": "ui.js",
 *   "native": {"linux-x86_64": "bin/helper-linux", "windows-x86_64": "bin/helper.exe"},
 *   "network": ["https://api.example.org", "*"]
 * }
 * </pre>
 * Levels: sandbox = own frames only, theme = also CSS for the whole client, ui = also an ES module, script
 * that runs in the client's windows with full access, native = also an own program per
 * platform, native, started by the client and talked to with JSON lines over stdin / stdout
 * Each level includes the ones before it
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ClientManifest(String level, Map<String, String> title, Map<String, String> pages, String theme,
                             String script, Map<String, String> nativePrograms, List<String> network) {

    public static final String FILE = "plugin.json";
    public static final String FOLDER = "fream-client/";
    public static final List<String> LEVELS = List.of("sandbox", "theme", "ui", "native");
    /**
     * Levels this client version supports, ui: 9b, native: 9c
     */
    public static final Set<String> SUPPORTED_LEVELS = Set.of("sandbox", "theme", "ui", "native");
    /**
     * Platforms of native programs: <os>-<arch> as the client reports it
     */
    public static final Set<String> PLATFORMS = Set.of("linux-x86_64", "linux-aarch64", "windows-x86_64",
            "windows-aarch64", "macos-x86_64", "macos-aarch64");
    public static final Set<String> SLOTS = Set.of("page", "gamePanel", "settings", "overlay", "background");

    public ClientManifest {
        title = title == null ? Map.of() : Map.copyOf(title);
        pages = pages == null ? Map.of() : Map.copyOf(pages);
        network = network == null ? List.of() : List.copyOf(network);
        nativePrograms = nativePrograms == null ? Map.of() : Map.copyOf(nativePrograms);
    }

    /**
     * Size limits of a client part, set by the admin in the settings
     * @param clientBytes: long all files of the client part together
     * @param nativeBytes: long one native program
     */
    public record Limits(long clientBytes, long nativeBytes) {

        /**
         * Setting: largest client part, MB
         */
        public static final String CLIENT_MAX_MB = "plugin_client_max_mb";
        /**
         * Setting: largest native program, MB
         */
        public static final String NATIVE_MAX_MB = "plugin_native_max_mb";
        public static final int DEFAULT_CLIENT_MB = 50;
        public static final int DEFAULT_NATIVE_MB = 40;
        public static final Limits DEFAULT = new Limits(DEFAULT_CLIENT_MB * MB, DEFAULT_NATIVE_MB * MB);

        /**
         * The limits as the settings set them, at least 1 MB each
         * @param settings: SettingsServiceInterface
         * @return Limits
         */
        public static Limits of(org.fream.settings.SettingsServiceInterface settings) {
            return new Limits(Math.max(1, settings.getIntSetting(CLIENT_MAX_MB, DEFAULT_CLIENT_MB)) * MB,
                    Math.max(1, settings.getIntSetting(NATIVE_MAX_MB, DEFAULT_NATIVE_MB)) * MB);
        }

        /**
         * Helper Method: Bytes as whole MB for messages
         * @param bytes: long
         * @return long MB
         */
        static long mb(long bytes) {
            return bytes / MB;
        }
    }

    private static final long MB = 1024L * 1024L;

    /**
     * JSON field "native", a Java keyword
     */
    @com.fasterxml.jackson.annotation.JsonCreator
    static ClientManifest create(@com.fasterxml.jackson.annotation.JsonProperty("level") String level,
                                 @com.fasterxml.jackson.annotation.JsonProperty("title") Map<String, String> title,
                                 @com.fasterxml.jackson.annotation.JsonProperty("pages") Map<String, String> pages,
                                 @com.fasterxml.jackson.annotation.JsonProperty("theme") String theme,
                                 @com.fasterxml.jackson.annotation.JsonProperty("script") String script,
                                 @com.fasterxml.jackson.annotation.JsonProperty("native") Map<String, String> nativePrograms,
                                 @com.fasterxml.jackson.annotation.JsonProperty("network") List<String> network) {
        return new ClientManifest(level, title, pages, theme, script, nativePrograms, network);
    }

    /**
     * SHA-256, hex of each native program, so the client checks the file before it starts it
     */
    public Map<String, String> nativeChecksums(Path location) throws IOException {
        Map<String, String> sums = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : nativePrograms.entrySet()) {
            byte[] bytes = file(location, FOLDER + e.getValue());
            if (bytes == null) continue;
            try {
                java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
                sums.put(e.getKey(), java.util.HexFormat.of().formatHex(md.digest(bytes)));
            } catch (java.security.NoSuchAlgorithmException ex) {
                throw new IOException(ex);
            }
        }
        return sums;
    }

    /**
     * Rank of the level, higher needs more trust
     * @return int index in LEVELS
     */
    public int levelRank() {
        return LEVELS.indexOf(level);
    }

    /**
     * Reads and checks the manifest of a plugin jar, or class folder, problems are added to the list
     * @param location: Path jar or class folder
     * @param problems: List for problems
     * @param limits: Limits sizes allowed by the settings
     * @return ClientManifest, null if it is missing or not readable
     */
    public static ClientManifest read(Path location, List<String> problems, Limits limits) {
        try {
            byte[] json = file(location, FOLDER + FILE);
            if (json == null) {
                problems.add("Client part: " + FOLDER + FILE + " is missing");
                return null;
            }
            ClientManifest m = new ObjectMapper().readValue(json, ClientManifest.class);
            m.check(location, problems, limits);
            return m;
        } catch (IOException | JacksonException e) {
            problems.add("Client part: " + FOLDER + FILE + " is not readable: " + e.getMessage());
            return null;
        }
    }

    /**
     * Helper Method: Checks level, entry and files of the manifest
     * @param location: Path of the client folder
     * @param problems: List for problems
     * @param limits: Limits sizes allowed by the settings
     * @throws IOException reading failed
     */
    private void check(Path location, List<String> problems, Limits limits) throws IOException {
        if (level == null || !LEVELS.contains(level)) {
            problems.add("Client part: level must be one of " + LEVELS + " (is " + level + ")");
            return;
        }
        if (!SUPPORTED_LEVELS.contains(level)) {
            problems.add("Client part: level " + level + " is not supported by this server yet");
        }
        if (script != null) {
            if (levelRank() < LEVELS.indexOf("ui")) {
                problems.add("Client part: a script needs at least level ui");
            } else if (!safe(script) || !(script.endsWith(".js") || script.endsWith(".mjs")) || file(location, FOLDER + script) == null) {
                problems.add("Client part: script " + script + " (a .js / .mjs file) is missing in " + FOLDER);
            }
        } else if ("ui".equals(level)) {
            problems.add("Client part: level ui needs a script (ES module with activate(fream))");
        }
        if (!nativePrograms.isEmpty() && levelRank() < LEVELS.indexOf("native")) {
            problems.add("Client part: native programs need level native");
        }
        if ("native".equals(level)) {
            if (nativePrograms.isEmpty()) {
                problems.add("Client part: level native needs at least one program in \"native\"");
            }
            for (Map.Entry<String, String> e : nativePrograms.entrySet()) {
                if (!PLATFORMS.contains(e.getKey())) {
                    problems.add("Client part: unknown platform " + e.getKey() + " (known: " + PLATFORMS + ")");
                    continue;
                }
                byte[] program = safe(e.getValue()) ? file(location, FOLDER + e.getValue()) : null;
                if (program == null) {
                    problems.add("Client part: native program " + e.getValue() + " is missing in " + FOLDER);
                } else if (program.length > limits.nativeBytes()) {
                    problems.add("Client part: native program " + e.getValue() + " is larger than "
                            + Limits.mb(limits.nativeBytes()) + " MB (setting " + Limits.NATIVE_MAX_MB + ")");
                }
            }
        }
        if (pages.isEmpty() && theme == null && script == null) {
            problems.add("Client part: no pages and no theme: nothing to show");
        }
        for (Map.Entry<String, String> e : pages.entrySet()) {
            if (!SLOTS.contains(e.getKey())) {
                problems.add("Client part: unknown page slot " + e.getKey() + " (known: " + SLOTS + ")");
            } else if (!safe(e.getValue()) || file(location, FOLDER + e.getValue()) == null) {
                problems.add("Client part: page " + e.getKey() + " (" + e.getValue() + ") is missing in " + FOLDER);
            }
        }
        if (theme != null) {
            if (levelRank() < LEVELS.indexOf("theme")) {
                problems.add("Client part: a theme needs at least level theme");
            } else if (!safe(theme) || !theme.endsWith(".css") || file(location, FOLDER + theme) == null) {
                problems.add("Client part: theme " + theme + " (a .css file) is missing in " + FOLDER);
            }
        }
        for (String host : network) {
            if (!"*".equals(host) && !validOrigin(host)) {
                problems.add("Client part: network entry " + host + " must be an origin like https://api.example.org or *");
            }
        }
    }

    /**
     * https://host[:port] without path
     */
    static boolean validOrigin(String origin) {
        try {
            URI uri = URI.create(origin);
            return ("https".equals(uri.getScheme()) || "http".equals(uri.getScheme())) && uri.getHost() != null
                    && (uri.getPath() == null || uri.getPath().isEmpty()) && uri.getQuery() == null && uri.getUserInfo() == null;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * Helper Method: Relative path without escape
     * @param path: String
     * @return true if safe
     */
    static boolean safe(String path) {
        if (path == null || path.isBlank() || path.startsWith("/") || path.contains("\\") || path.contains(":")) return false;
        for (String part : path.split("/")) {
            if (part.isEmpty() || part.equals(".") || part.equals("..")) return false;
        }
        return true;
    }

    /**
     * A file of the jar / class folder, null if missing
     */
    static byte[] file(Path location, String entry) throws IOException {
        if (Files.isDirectory(location)) {
            Path f = location.resolve(entry).normalize();
            return f.startsWith(location) && Files.isRegularFile(f) ? Files.readAllBytes(f) : null;
        }
        try (ZipFile zip = new ZipFile(location.toFile())) {
            ZipEntry e = zip.getEntry(entry);
            if (e == null || e.isDirectory()) return null;
            try (InputStream in = zip.getInputStream(e)) {
                return in.readAllBytes();
            }
        }
    }

    /**
     * All files of the client part, relative to fream-client/, for the client's download
     * @param location: Path jar or class folder
     * @param maxBytes: long all files together, from {@link Limits#clientBytes()}
     * @return Map of path and content
     * @throws IOException not readable or larger than maxBytes
     */
    public static Map<String, byte[]> clientFiles(Path location, long maxBytes) throws IOException {
        Map<String, byte[]> files = new LinkedHashMap<>();
        long total = 0;
        if (Files.isDirectory(location)) {
            Path root = location.resolve(FOLDER);
            if (!Files.isDirectory(root)) return files;
            List<Path> all;
            try (var walk = Files.walk(root)) {
                all = new ArrayList<>(walk.filter(Files::isRegularFile).sorted().toList());
            }
            for (Path f : all) {
                byte[] bytes = Files.readAllBytes(f);
                total += bytes.length;
                if (total > maxBytes) throw tooLarge(maxBytes);
                files.put(root.relativize(f).toString().replace('\\', '/'), bytes);
            }
            return files;
        }
        try (ZipFile zip = new ZipFile(location.toFile())) {
            List<? extends ZipEntry> entries = zip.stream()
                    .filter(e -> !e.isDirectory() && e.getName().startsWith(FOLDER) && e.getName().length() > FOLDER.length())
                    .sorted(java.util.Comparator.comparing(ZipEntry::getName)).toList();
            for (ZipEntry e : entries) {
                String rel = e.getName().substring(FOLDER.length());
                if (!safe(rel)) continue;
                try (InputStream in = zip.getInputStream(e)) {
                    byte[] bytes = in.readNBytes((int) Math.min(maxBytes + 1, Integer.MAX_VALUE - 8));
                    total += bytes.length;
                    if (total > maxBytes) throw tooLarge(maxBytes);
                    files.put(rel, bytes);
                }
            }
        }
        return files;
    }

    /**
     * Helper Method: Error of a client part above the limit
     * @param maxBytes: long limit
     * @return IOException
     */
    private static IOException tooLarge(long maxBytes) {
        return new IOException("Client part larger than " + Limits.mb(maxBytes) + " MB (setting " + Limits.CLIENT_MAX_MB + ")");
    }
}
