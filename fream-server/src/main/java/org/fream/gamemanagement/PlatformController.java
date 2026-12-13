package org.fream.gamemanagement;

import org.fream.gamemanagement.database.platform.Platform;
import org.fream.gamemanagement.database.platform.PlatformServiceInterface;
import org.fream.gamemanagement.database.platform.PlatformServiceInterface.PlatformInUseException;
import org.fream.gamemanagement.database.platform.PlatformServiceInterface.PlatformUsage;
import org.fream.permission.CorePermissions;
import org.fream.plugin.RequiresPermission;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The platforms games run on natively: listed for everyone, managed by admins
 */
@RestController
@RequestMapping("/api/gm")
public class PlatformController {

    private final PlatformServiceInterface platforms;

    public PlatformController(PlatformServiceInterface platforms) {
        this.platforms = platforms;
    }

    /**
     * Every platform, sorted by name: {@code [{"id", "name"}]}.
     */
    @GetMapping("/platforms")
    @PreAuthorize("isAuthenticated()")
    public List<Map<String, Object>> list() {
        return platforms.findAll().stream().map(PlatformController::view).toList();
    }

    /**
     * Where each platform is used, by id: {@code {"<id>": {"games", "libraries", "executors"}}}.
     */
    @GetMapping("/platforms/usage")
    @PreAuthorize("isAuthenticated()")
    @RequiresPermission(CorePermissions.ADMIN_GAMES)
    public Map<String, PlatformUsage> usage() {
        Map<String, PlatformUsage> out = new LinkedHashMap<>();
        for (Platform p : platforms.findAll()) {
            out.put(p.getId().toString(), platforms.usage(p.getId()));
        }
        return out;
    }

    /**
     * {@code {"name": ""}}
     */
    @PostMapping("/platforms")
    @PreAuthorize("isAuthenticated()")
    @RequiresPermission(CorePermissions.ADMIN_GAMES)
    public ResponseEntity<?> create(@RequestBody Map<String, String> body) {
        try {
            return ResponseEntity.ok(view(platforms.create(body == null ? null : body.get("name"))));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "INVALID_PLATFORM", "message", e.getMessage()));
        }
    }

    /**
     * {@code {"name": ""}}
     */
    @PutMapping("/platforms/{id}")
    @PreAuthorize("isAuthenticated()")
    @RequiresPermission(CorePermissions.ADMIN_GAMES)
    public ResponseEntity<?> rename(@PathVariable UUID id, @RequestBody Map<String, String> body) {
        if (platforms.findById(id).isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "UNKNOWN_PLATFORM"));
        }
        try {
            return ResponseEntity.ok(view(platforms.rename(id, body == null ? null : body.get("name"))));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "INVALID_PLATFORM", "message", e.getMessage()));
        }
    }

    /**
     * Refused with 409 PLATFORM_IN_USE and the counts while games, libraries or executors use it
     */
    @DeleteMapping("/platforms/{id}")
    @PreAuthorize("isAuthenticated()")
    @RequiresPermission(CorePermissions.ADMIN_GAMES)
    public ResponseEntity<?> delete(@PathVariable UUID id) {
        if (platforms.findById(id).isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "UNKNOWN_PLATFORM"));
        }
        try {
            platforms.delete(id);
            return ResponseEntity.noContent().build();
        } catch (PlatformInUseException e) {
            PlatformUsage u = e.usage();
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "PLATFORM_IN_USE",
                    "games", u.games(), "libraries", u.libraries(), "executors", u.executors()));
        }
    }

    /**
     * Helper Method: Platform as JSON map
     * @param p: Platform
     * @return Map id and name
     */
    private static Map<String, Object> view(Platform p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", p.getId());
        m.put("name", p.getName());
        return m;
    }
}
