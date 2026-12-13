package org.fream.plugin;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Static files of a plugin from its own jar
 * fream-admin/ served under /api/plugins/<id>/admin/, fream-client/ under /api/plugins/<id>/client/
 * No login needed, files only, an iframe cannot send the token header
 * Only while the plugin runs, checked by the plugin endpoint interceptor
 */
@RestController
public class PluginAssetController {

    static final String ADMIN_FOLDER = "fream-admin/";
    static final String CLIENT_FOLDER = "fream-client/";
    private static final long MAX_FILE_BYTES = 50L * 1024 * 1024;
    private static final Map<String, String> TYPES = Map.ofEntries(
            Map.entry("html", "text/html;charset=UTF-8"), Map.entry("htm", "text/html;charset=UTF-8"),
            Map.entry("js", "text/javascript;charset=UTF-8"), Map.entry("mjs", "text/javascript;charset=UTF-8"),
            Map.entry("css", "text/css;charset=UTF-8"), Map.entry("json", "application/json"),
            Map.entry("svg", "image/svg+xml"), Map.entry("png", "image/png"), Map.entry("jpg", "image/jpeg"),
            Map.entry("jpeg", "image/jpeg"), Map.entry("gif", "image/gif"), Map.entry("webp", "image/webp"),
            Map.entry("ico", "image/x-icon"), Map.entry("woff", "font/woff"), Map.entry("woff2", "font/woff2"),
            Map.entry("wasm", "application/wasm"), Map.entry("txt", "text/plain;charset=UTF-8"),
            Map.entry("map", "application/json"));

    private final PluginRegistry registry;

    public PluginAssetController(PluginRegistry registry) {
        this.registry = registry;
    }

    /**
     * File of the admin pages
     * @param id: String plugin
     * @param request: HttpServletRequest for the rest of the path
     * @return ResponseEntity file or 404
     */
    @GetMapping({"/api/plugins/{id}/admin", "/api/plugins/{id}/admin/**"})
    public ResponseEntity<byte[]> admin(@PathVariable String id, HttpServletRequest request) {
        return serve(id, ADMIN_FOLDER, rest(request, "/api/plugins/" + id + "/admin"));
    }

    /**
     * File of the client part
     * @param id: String plugin
     * @param request: HttpServletRequest for the rest of the path
     * @return ResponseEntity file or 404
     */
    @GetMapping({"/api/plugins/{id}/client", "/api/plugins/{id}/client/**"})
    public ResponseEntity<byte[]> client(@PathVariable String id, HttpServletRequest request) {
        return serve(id, CLIENT_FOLDER, rest(request, "/api/plugins/" + id + "/client"));
    }

    /**
     * Helper Method: Path after a prefix
     * @param request: HttpServletRequest
     * @param prefix: String endpoint prefix
     * @return String rest of the path
     */
    private static String rest(HttpServletRequest request, String prefix) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        String rest = path.length() > prefix.length() ? path.substring(prefix.length() + 1) : "";
        return java.net.URLDecoder.decode(rest, java.nio.charset.StandardCharsets.UTF_8);
    }

    /**
     * A path inside the folder: no "..", no absolute path, no backslashes, empty / "dir/" means index.html
     */
    static Optional<String> safePath(String rest) {
        if (rest == null) return Optional.empty();
        if (rest.isEmpty() || rest.endsWith("/")) rest = rest + "index.html";
        if (rest.startsWith("/") || rest.contains("\\") || rest.contains("\0") || rest.contains(":")) return Optional.empty();
        for (String part : rest.split("/")) {
            if (part.isEmpty() || part.equals(".") || part.equals("..")) return Optional.empty();
        }
        return Optional.of(rest);
    }

    /**
     * Helper Method: File of a folder in the plugin jar
     * @param id: String plugin
     * @param folder: String folder in the jar
     * @param rest: String file path
     * @return ResponseEntity file or 404
     */
    private ResponseEntity<byte[]> serve(String id, String folder, String rest) {
        Optional<String> file = safePath(rest);
        Optional<Path> location = registry.pluginLocation(id);
        if (file.isEmpty() || location.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        Optional<byte[]> content;
        try {
            content = read(location.get(), folder + file.get());
        } catch (IOException | URISyntaxException | RuntimeException e) {
            return ResponseEntity.notFound().build();
        }
        if (content.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        String name = file.get();
        String extension = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT) : "";
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(TYPES.getOrDefault(extension, "application/octet-stream")))
                .cacheControl(CacheControl.noCache())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "frame-ancestors 'self'")
                .body(content.get());
    }

    /**
     * Reads an entry of the jar, or class folder the plugin class was loaded from
     */
    private static Optional<byte[]> read(Path location, String entry) throws IOException, URISyntaxException {
        if (Files.isDirectory(location)) {
            Path file = location.resolve(entry).normalize();
            if (!file.startsWith(location) || !Files.isRegularFile(file) || Files.size(file) > MAX_FILE_BYTES) {
                return Optional.empty();
            }
            return Optional.of(Files.readAllBytes(file));
        }
        try (ZipFile zip = new ZipFile(location.toFile())) {
            ZipEntry e = zip.getEntry(entry);
            if (e == null || e.isDirectory() || e.getSize() > MAX_FILE_BYTES) {
                return Optional.empty();
            }
            try (InputStream in = zip.getInputStream(e)) {
                return Optional.of(in.readNBytes((int) MAX_FILE_BYTES));
            }
        }
    }

    /**
     * Helper Method: Folders served from plugin jars
     * @return List of folders
     */
    static List<String> folders() {
        return List.of(ADMIN_FOLDER, CLIENT_FOLDER);
    }
}
