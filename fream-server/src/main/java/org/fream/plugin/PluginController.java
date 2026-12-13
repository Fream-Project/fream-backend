package org.fream.plugin;

import org.fream.plugin.launch.PluginLaunchService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Plugin list for clients and the plugin menu of the admin UI
 */
@RestController
public class PluginController {

    private final PluginRegistry registry;
    private final PluginLaunchService launchService;
    private final org.fream.plugin.data.PluginDataDeletionService dataDeletion;
    private final org.fream.plugin.launch.PluginUploadService uploads;
    private final org.fream.plugin.launch.PluginRepositoryService repositories;
    private final org.fream.settings.SettingsServiceInterface settings;

    public PluginController(PluginRegistry registry, PluginLaunchService launchService,
                            org.fream.plugin.data.PluginDataDeletionService dataDeletion,
                            org.fream.plugin.launch.PluginUploadService uploads,
                            org.fream.plugin.launch.PluginRepositoryService repositories,
                            org.fream.settings.SettingsServiceInterface settings) {
        this.registry = registry;
        this.launchService = launchService;
        this.dataDeletion = dataDeletion;
        this.uploads = uploads;
        this.repositories = repositories;
        this.settings = settings;
    }

    /**
     * Uploads a plugin jar, and optionally its .sig into staging/, taken over by the next start
     */
    @PostMapping("/api/admin/plugins/upload")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_PLUGINS)
    public ResponseEntity<?> upload(@RequestParam("file") org.springframework.web.multipart.MultipartFile file,
                                    @RequestParam(value = "signature", required = false) org.springframework.web.multipart.MultipartFile signature) {
        try {
            var staged = uploads.stage(org.fream.mediamanagement.MultipartFileUpload.of(file),
                    signature == null || signature.isEmpty() ? null : org.fream.mediamanagement.MultipartFileUpload.of(signature));
            // own version, no auto update over it
            repositories.forgetOrigin(staged.manifest().id());
            return ResponseEntity.ok(stagedView(staged));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "INVALID_PLUGIN_JAR", "message", e.getMessage()));
        } catch (java.io.IOException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", "PLUGIN_FOLDER", "message", e.getMessage()));
        }
    }

    /**
     * Uploaded jars waiting for the restart
     * @return ResponseEntity list of staged jars
     */
    @GetMapping("/api/admin/plugins/staging")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_PLUGINS)
    public ResponseEntity<?> staged() throws java.io.IOException {
        return ResponseEntity.ok(uploads.staged().stream().map(PluginController::stagedView).toList());
    }

    /**
     * Removes an uploaded jar before the restart
     * @param fileName: String jar name
     * @return ResponseEntity ok or 400
     */
    @org.springframework.web.bind.annotation.DeleteMapping("/api/admin/plugins/staging/{fileName}")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_PLUGINS)
    public ResponseEntity<?> removeStaged(@PathVariable String fileName) throws java.io.IOException {
        try {
            return uploads.removeStagedFile(fileName) ? ResponseEntity.ok(Map.of("removed", fileName))
                    : ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "NOT_STAGED"));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "INVALID_FILE_NAME", "message", e.getMessage()));
        }
    }

    /**
     * Uninstalls a plugin at the next start, value=false withdraws it, its data stays
     */
    @PostMapping("/api/admin/plugins/{id}/uninstall")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_PLUGINS)
    public ResponseEntity<?> uninstall(@PathVariable String id, @RequestParam(defaultValue = "true") boolean value) {
        try {
            return ResponseEntity.ok(Map.of("pendingRemoval",
                    org.fream.plugin.launch.PluginLauncher.markForRemoval(launchService.directory(), id, value).pendingRemoval()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "UNKNOWN_PLUGIN", "message", e.getMessage()));
        } catch (java.io.IOException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", "PLUGIN_FOLDER", "message", e.getMessage()));
        }
    }

    /**
     * The added repositories with their plugins, installed version / update / kind / rights
     */
    @GetMapping("/api/admin/plugins/repositories")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_PLUGINS)
    public org.fream.plugin.launch.PluginRepositoryService.Overview repositoryOverview() {
        return repositories.overview();
    }

    /**
     * @param fingerprint: String the key fingerprint the admin confirmed, empty for a catalog without key
     */
    public record RepositoryForm(String url, String fingerprint) {
    }

    /**
     * Reads a catalog before adding it: its name and the fingerprint of its key, for the admin to confirm
     */
    @GetMapping("/api/admin/plugins/repositories/preview")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_PLUGINS)
    public ResponseEntity<?> previewRepository(@RequestParam String url) {
        try {
            return ResponseEntity.ok(repositories.preview(url));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "INVALID_REPOSITORY", "message", e.getMessage()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        }
    }

    /**
     * Adds a repository and pins the key the admin confirmed, its catalog is read again
     */
    @PostMapping("/api/admin/plugins/repositories")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_PLUGINS)
    public ResponseEntity<?> addRepository(@org.springframework.web.bind.annotation.RequestBody RepositoryForm form) {
        try {
            return ResponseEntity.ok(Map.of("url", repositories.addRepository(form == null ? null : form.url(),
                    form == null ? null : form.fingerprint())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "INVALID_REPOSITORY", "message", e.getMessage()));
        } catch (org.fream.plugin.launch.PluginRepositoryService.KeyMismatchException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "KEY_MISMATCH", "message", e.getMessage()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        }
    }

    /**
     * Confirms the key a catalog names after it changed, the old key is no longer trusted
     */
    @PostMapping("/api/admin/plugins/repositories/key")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_PLUGINS)
    public ResponseEntity<?> confirmRepositoryKey(@org.springframework.web.bind.annotation.RequestBody RepositoryForm form) {
        try {
            var change = repositories.confirmKey(form == null ? null : form.url(), form == null ? null : form.fingerprint());
            return ResponseEntity.ok(Map.of("changed", change != null));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "INVALID_REPOSITORY", "message", e.getMessage()));
        } catch (org.fream.plugin.launch.PluginRepositoryService.KeyMismatchException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "KEY_MISMATCH", "message", e.getMessage()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        }
    }

    /**
     * Removes a repository, refused while plugins from it update automatically
     */
    @org.springframework.web.bind.annotation.DeleteMapping("/api/admin/plugins/repositories")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_PLUGINS)
    public ResponseEntity<?> removeRepository(@RequestParam String url) {
        try {
            repositories.removeRepository(url);
            return ResponseEntity.ok(Map.of("removed", url));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "UNKNOWN_REPOSITORY", "message", e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "REPOSITORY_IN_USE", "message", e.getMessage()));
        }
    }

    /**
     * Auto update of a plugin installed from a repository
     */
    @PostMapping("/api/admin/plugins/{id}/auto-update")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_PLUGINS)
    public ResponseEntity<?> setAutoUpdate(@PathVariable String id, @RequestParam boolean value) {
        try {
            return ResponseEntity.ok(repositories.setAutoUpdate(id, value));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "NO_REPOSITORY_ORIGIN", "message", e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "REPOSITORY_REMOVED", "message", e.getMessage()));
        }
    }

    /**
     * Downloads a plugin, and missing dependencies from a repository into staging/.
     */
    @PostMapping("/api/admin/plugins/repositories/install")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_PLUGINS)
    public ResponseEntity<?> installFromRepository(@RequestParam String repository, @RequestParam String id,
                                                   @RequestParam(required = false) String version) {
        try {
            return ResponseEntity.ok(repositories.install(repository, id, version).stream().map(PluginController::stagedView).toList());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "INSTALL_FAILED", "message", e.getMessage()));
        } catch (java.io.IOException e) {
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(Map.of("error", "DOWNLOAD_FAILED", "message", e.getMessage()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        }
    }

    /**
     * Helper Method: Staged jar as JSON map
     * @param staged: Staged jar
     * @return Map of data
     */
    private static Map<String, Object> stagedView(org.fream.plugin.launch.PluginUploadService.Staged staged) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("fileName", staged.fileName());
        m.put("id", staged.manifest() == null ? "" : nullToEmpty(staged.manifest().id()));
        m.put("name", staged.manifest() == null ? "" : nullToEmpty(staged.manifest().name()));
        m.put("version", staged.manifest() == null ? "" : nullToEmpty(staged.manifest().version()));
        m.put("signed", staged.signed());
        return m;
    }

    /**
     * Deletes the plugin's data, schema, key-value entries, settings, only while it is switched off
     */
    @PostMapping("/api/admin/plugins/{id}/delete-data")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_PLUGINS)
    public ResponseEntity<?> deleteData(@PathVariable String id) {
        try {
            return ResponseEntity.ok(dataDeletion.deleteData(id));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "INVALID_PLUGIN_ID", "message", e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "PLUGIN_RUNNING", "message", e.getMessage()));
        } catch (java.sql.SQLException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", "DATABASE", "message", e.getMessage()));
        }
    }

    /**
     * What the last start decided about the plugin jars, also those not loaded, and why, plus the folder
     */
    @GetMapping("/api/admin/plugins/launch")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_PLUGINS)
    public Map<String, Object> launchState() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("directory", launchService.directory().root().toString());
        m.put("startError", launchService.startError() == null ? "" : launchService.startError());
        m.put("state", launchService.state());
        return m;
    }

    /**
     * Check before a restart: what the next start would decide, signatures of new jars in staging etc..
     */
    @PostMapping("/api/admin/plugins/launch/check")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_PLUGINS)
    public ResponseEntity<?> checkLaunch() {
        try {
            return ResponseEntity.ok(launchService.check());
        } catch (java.io.IOException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", "PLUGIN_FOLDER", "message", e.getMessage()));
        }
    }

    /**
     * Admin confirms loading a plugin without trusted signature, for its jar as it is now, or withdraws it
     */
    @PostMapping("/api/admin/plugins/launch/{id}/accept")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_PLUGINS)
    public ResponseEntity<?> acceptUntrusted(@PathVariable String id, @RequestParam boolean value) {
        try {
            return ResponseEntity.ok(launchService.accept(id, value));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "UNKNOWN_PLUGIN", "message", e.getMessage()));
        } catch (java.io.IOException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", "PLUGIN_FOLDER", "message", e.getMessage()));
        }
    }

    /**
     * All plugins incl, rejected ones, with state, problems, requirements and rights
     */
    @GetMapping("/api/admin/plugins")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_PLUGINS)
    public List<Map<String, Object>> allPlugins() {
        return registry.findAll().stream().map(this::adminView).toList();
    }

    /**
     * Switches a plugin on or off
     * @param id: String plugin
     * @param value: boolean on
     * @return ResponseEntity plugin or 409
     */
    @PostMapping("/api/admin/plugins/{id}/enabled")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_PLUGINS)
    public ResponseEntity<?> setEnabled(@PathVariable String id, @RequestParam boolean value) {
        try {
            return ResponseEntity.ok(adminView(registry.setEnabled(id, value)));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "UNKNOWN_PLUGIN", "message", e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "PLUGIN_REJECTED", "message", e.getMessage()));
        }
    }

    /**
     * Helper Method: Plugin as JSON map for the admin
     * @param info: PluginInfo
     * @return Map of data
     */
    private Map<String, Object> adminView(PluginInfo info) {
        PluginDescriptor d = info.descriptor();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", d.id());
        m.put("name", nullToEmpty(d.name()));
        m.put("version", nullToEmpty(d.version()));
        m.put("author", nullToEmpty(d.author()));
        m.put("description", nullToEmpty(d.description()));
        m.put("state", info.state().name());
        m.put("problems", info.problems());
        m.put("requiredApi", nullToEmpty(d.requiredApi()));
        m.put("requiredBackend", nullToEmpty(d.requiredBackend()));
        m.put("requiredClient", nullToEmpty(d.requiredClient()));
        m.put("dependencies", d.dependencies().stream().filter(java.util.Objects::nonNull).map(dep -> Map.of(
                "pluginId", nullToEmpty(dep.pluginId()), "versions", nullToEmpty(dep.versions()), "optional", dep.optional())).toList());
        m.put("permissions", d.permissions().stream().filter(java.util.Objects::nonNull).map(p -> Map.of(
                "key", nullToEmpty(p.key()), "name", nullToEmpty(p.name()), "description", nullToEmpty(p.description()))).toList());
        m.put("hasClientPart", d.clientBundle() != null && !d.clientBundle().isBlank());
        m.put("clientRequired", d.clientRequired());
        boolean hasClient = d.clientBundle() != null && !d.clientBundle().isBlank();
        boolean clientOnly = registry.isClientOnly(d.id());
        m.put("kind", clientOnly ? "client" : hasClient ? "client-server" : "server");
        m.put("clientLevel", registry.clientManifest(d.id()).map(org.fream.plugin.client.ClientManifest::level).orElse(""));
        m.put("origin", repositories.origin(d.id()).orElse(null));
        m.put("hasConfigPage", d.configPage() != null && !d.configPage().isBlank());
        m.put("configPage", d.configPage() == null || d.configPage().isBlank() ? ""
                : "/api/plugins/" + d.id() + "/admin/" + d.configPage());
        // Its settings, plugin.<id>.*, without the on/off switch: the admin UI's generic form behind the gear icon
        String prefix = "plugin." + d.id() + ".";
        m.put("settings", settings.findAll().stream()
                .filter(s -> s.getKey().startsWith(prefix) && !s.getKey().equals(PluginRegistry.enabledSettingKey(d.id())))
                .map(org.fream.settings.SettingsController::view)
                .toList());
        return m;
    }

    /**
     * Helper Method: Null as empty
     * @param value: String
     * @return String
     */
    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
