package org.fream.plugin;

/**
 * Plugin page with its own entry in the admin navigation, besides the configuration page behind the gear icon
 * Shown to admins with permission while the plugin runs, full size below the navigation
 * Gets the admin login with postMessage like the configuration page
 * @param key: String page name [a-z0-9][a-z0-9-]{0,39}, unique in the plugin, part of its admin address
 * @param title: String text of the navigation entry
 * @param path: String page relative to fream-admin/ of the jar
 * @param permission: String right an admin needs, plugin.<id>.<name> or a core right, endpoints check it themselves
 * @param badge: String endpoint relative to /api/plugins/<id>/ answering {"count": n}, shown when above 0, null for
 * none
 */
public record AdminPage(String key, String title, String path, String permission, String badge) {

    /**
     * Page without a counter
     * @param key: String page name
     * @param title: String text of the navigation entry
     * @param path: String page relative to fream-admin/
     * @param permission: String right an admin needs
     * @return AdminPage without badge
     */
    public static AdminPage of(String key, String title, String path, String permission) {
        return new AdminPage(key, title, path, permission, null);
    }

    /**
     * Same page with a counter
     * @param badge: String endpoint relative to /api/plugins/<id>/
     * @return AdminPage with badge
     */
    public AdminPage withBadge(String badge) {
        return new AdminPage(key, title, path, permission, badge);
    }
}
