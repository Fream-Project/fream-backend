package org.fream.gamemanagement;

import org.fream.gamemanagement.database.library.Library;
import org.fream.gamemanagement.database.platform.PlatformServiceInterface;
import org.fream.gamemanagement.database.library.LibraryServiceInterface;
import org.fream.gamemanagement.dto.LibraryForm;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.FileNotFoundException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * REST endpoints of the libraries and scans
 */
@RestController
@RequestMapping("/api/gm")
public class LibraryController {

    private final LibraryServiceInterface libraryService;
    private final LibraryWatchtower libraryWatchtower;
    private final LibraryAdminServiceInterface libraryAdminService;
    private final TaskProgressServiceInternal taskProgressService;
    private final GameSizeCache gameSizeCache;

    private final org.fream.permission.RoleService roleService;
    private final org.fream.permission.PermissionService permissions;
    private final PlatformServiceInterface platforms;

    public LibraryController(LibraryServiceInterface libraryService,
                             LibraryWatchtower libraryWatchtower,
                             LibraryAdminServiceInterface libraryAdminService,
                             TaskProgressServiceInternal taskProgressService,
                             GameSizeCache gameSizeCache,
                             org.fream.permission.RoleService roleService,
                             org.fream.permission.PermissionService permissions,
                             PlatformServiceInterface platforms) {
        this.platforms = platforms;
        this.roleService = roleService;
        this.permissions = permissions;
        this.gameSizeCache = gameSizeCache;
        this.libraryService = libraryService;
        this.libraryWatchtower = libraryWatchtower;
        this.libraryAdminService = libraryAdminService;
        this.taskProgressService = taskProgressService;
    }

    @GetMapping("/libraries")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_PANEL)
    public ResponseEntity<?> getAllLibraries() {
        List<? extends Library> libraryList = libraryService.findAll();
        Map<String, Map<String, ?>> ret = new HashMap<>();

        for (Library library : libraryList) {
            Map<String, Object> data = new HashMap<>();
            data.put("name", library.getName() != null ? library.getName() : "");
            data.put("folderPath", library.getFolderPath() != null ? library.getFolderPath() : "");
            data.put("defaultPlatformId", library.getDefaultPlatformId() != null ? library.getDefaultPlatformId().toString() : null);
            ret.put(library.getId().toString(), data);
        }

        return ResponseEntity.ok(ret);
    }

    /**
     * Creates a library
     * @param libraryForm: LibraryForm name, path and default platform
     * @return ResponseEntity library, 400 for unknown platform
     */
    @PostMapping("/library/add")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_LIBRARIES)
    public ResponseEntity<?> addLibrary(@RequestBody LibraryForm libraryForm) throws FileNotFoundException {
        UUID platform;
        try {
            platform = platformOrNull(libraryForm.defaultPlatformId());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "UNKNOWN_PLATFORM"));
        }
        libraryService.createLibrary(libraryForm.name(), libraryForm.folderPath(), platform);
        // new content right content.library.<id>
        permissions.invalidateAll();
        return ResponseEntity.ok(Map.of("message", "Library added!"));
    }

    /**
     * Starts a scan of one library
     * @param libraryUUID: String id of the library
     * @return ResponseEntity ok or 404
     */
    @PostMapping("/library/scan")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_LIBRARIES)
    public ResponseEntity<?> scanLibrary(@RequestParam String libraryUUID) {
        UUID uuid = UUID.fromString(libraryUUID);
        if (libraryService.existsById(uuid)) {
            libraryWatchtower.scanLibrary(uuid);
            gameSizeCache.invalidateAll();
            return ResponseEntity.ok("Scan initiated");
        } else {
            return ResponseEntity.status(404).body("Library not found!");
        }
    }

    /**
     * Starts a scan of all libraries
     * @return ResponseEntity ok
     */
    @PostMapping("/library/scan/all")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_LIBRARIES)
    public ResponseEntity<?> scanAllLibraries() {
        libraryWatchtower.scanAllLibraries();
        gameSizeCache.invalidateAll();
        return ResponseEntity.ok("Scans initiated");
    }

    /**
     * Generic endpoint for listening to any background task progress stream
     */
    @GetMapping("/tasks/status")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_PANEL)
    public SseEmitter taskStatus(@RequestParam String name, HttpServletResponse response) {
        TaskProgressService.disableProxyBuffering(response);
        return taskProgressService.createEmitter(name);
    }

    /**
     * Library with folders and games
     * @param libraryUUID: String id of the library
     * @return ResponseEntity details or 404
     */
    @GetMapping("/library/details")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_LIBRARIES)
    public ResponseEntity<?> getLibraryInformation(@RequestParam String libraryUUID) {
        Map<String, Object> details = libraryAdminService.getLibraryDetails(UUID.fromString(libraryUUID));
        if (details != null) {
            return ResponseEntity.ok(details);
        } else {
            return ResponseEntity.status(404).body("Library not found!");
        }
    }

    /**
     * Removes a scanned folder and its game
     * @param libraryUUID: String id of the library
     * @param scannedFolder: String folder name
     * @param gameUUID: String id of the game
     * @return ResponseEntity ok or 404
     */
    @PostMapping("/library/removeScannedFolder")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_LIBRARIES)
    public ResponseEntity<?> removeScannedFolder(
            @RequestParam String libraryUUID,
            @RequestParam String scannedFolder,
            @RequestParam String gameUUID) {

        boolean success = libraryAdminService.removeScannedFolder(UUID.fromString(libraryUUID), scannedFolder, gameUUID);
        if (success) {
            return ResponseEntity.ok("Scanned-Folder removed!");
        } else {
            return ResponseEntity.status(404).body("Library or Scanned-Folder not found!");
        }
    }

    /**
     * Changes name, path or default platform
     * @param libraryUUID: String id of the library
     * @param newName: String new name, optional
     * @param newLibraryPath: String new path, optional
     * @param defaultPlatformId: String platform, empty for none
     * @return ResponseEntity ok, 400 or 404
     */
    @PostMapping("/library/update")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_LIBRARIES)
    public ResponseEntity<?> updateLibrary(
            @RequestParam String libraryUUID,
            @RequestParam(required = false) String newName,
            @RequestParam(required = false) String newLibraryPath,
            @RequestParam(required = false) String defaultPlatformId) {

        UUID id = UUID.fromString(libraryUUID);
        if (defaultPlatformId != null) {
            try {
                libraryAdminService.setDefaultPlatform(id, platformOrNull(defaultPlatformId));
            } catch (IllegalArgumentException e) {
                return ResponseEntity.badRequest().body(Map.of("error", "UNKNOWN_PLATFORM"));
            }
        }
        boolean updated = libraryAdminService.updateLibrary(id, newName, newLibraryPath);
        if (updated) {
            return ResponseEntity.ok("Library updated!");
        } else {
            return ResponseEntity.ok("Nothing changed to update!");
        }
    }

    /**
     * Removes a library and its content right
     * @param libraryUUID: String id of the library
     * @return ResponseEntity ok or 404
     */
    @PostMapping("/library/remove")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_LIBRARIES)
    public ResponseEntity<?> removeLibrary(@RequestParam String libraryUUID) {
        boolean removed = libraryAdminService.removeLibrary(UUID.fromString(libraryUUID));
        if (removed) {
            roleService.forgetPermission(org.fream.permission.CorePermissions.CONTENT_LIBRARY_PREFIX + libraryUUID);
            return ResponseEntity.ok("Library deleted");
        } else {
            return ResponseEntity.status(404).body("Library not found!");
        }
    }

    @GetMapping("/emitters")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_PANEL)
    public ResponseEntity<?> getRunningTasks() {
        return ResponseEntity.ok(taskProgressService.getActiveEmitters());
    }

    /**
     * The pages of the admin panel that running tasks open, task name to path
     */
    @GetMapping("/tasks/links")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_PANEL)
    public ResponseEntity<?> getTaskLinks() {
        return ResponseEntity.ok(taskProgressService.links());
    }

    /**
     * A platform id given by an admin: null or empty means none, anything else must be a platform
     */
    private UUID platformOrNull(String id) {
        if (id == null || id.isBlank()) return null;
        UUID uuid = UUID.fromString(id.trim());
        if (platforms.findById(uuid).isEmpty()) throw new IllegalArgumentException("Unknown platform");
        return uuid;
    }
}
