package org.fream.plugin;

import org.fream.permission.CorePermissions;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.*;

/**
 * The pages plugins add to the navigation of the admin panel, {@link AdminPage}, for the admin who asks
 */
@RestController
public class PluginAdminPagesController {

    private final PluginRegistry registry;
    private final CurrentUserAccess currentUser;
    private final PermissionCheck permissions;

    public PluginAdminPagesController(PluginRegistry registry, CurrentUserAccess currentUser, PermissionCheck permissions) {
        this.registry = registry;
        this.currentUser = currentUser;
        this.permissions = permissions;
    }

    /**
     * Pages of running plugins whose right the admin has, in the order of the plugins and their declaration
     * url is the page, badge the endpoint of its counter or null
     */
    @GetMapping("/api/admin/plugin-pages")
    @PreAuthorize("isAuthenticated()")
    @RequiresPermission(CorePermissions.ADMIN_PANEL)
    public ResponseEntity<?> pages() {
        UUID user = currentUser.currentUserId().orElse(null);
        if (user == null) {
            return ResponseEntity.status(401).build();
        }
        return ResponseEntity.ok(visiblePages(user));
    }

    /**
     * Admin pages of running plugins the user may open
     * @param user: UUID of the admin
     * @return List of page entries
     */
    List<Map<String, Object>> visiblePages(UUID user) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (PluginInfo info : registry.findAll()) {
            if (info.state() != PluginState.ENABLED) continue;
            PluginDescriptor d = info.descriptor();
            for (AdminPage page : d.adminPages()) {
                if (!permissions.has(user, page.permission())) continue;
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("pluginId", d.id());
                m.put("pluginName", d.name() == null ? d.id() : d.name());
                m.put("key", page.key());
                m.put("title", page.title());
                m.put("url", "/api/plugins/" + d.id() + "/admin/" + page.path());
                m.put("badge", page.badge() == null ? null : "/api/plugins/" + d.id() + "/" + page.badge());
                out.add(m);
            }
        }
        return out;
    }
}
