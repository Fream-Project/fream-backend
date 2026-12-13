package org.fream.plugin;

/**
 * Another plugin a plugin needs
 * @param pluginId: String id of the other plugin
 * @param versions: String accepted VersionRange, empty for any
 * @param optional: boolean plugin works without it too, only loaded first if present
 */
public record PluginDependency(String pluginId, String versions, boolean optional) {

    /**
     * Dependency the plugin cannot work without
     * @param pluginId: String id of the other plugin
     * @param versions: String accepted VersionRange
     * @return PluginDependency required
     */
    public static PluginDependency required(String pluginId, String versions) {
        return new PluginDependency(pluginId, versions, false);
    }

    /**
     * Dependency loaded first if present
     * @param pluginId: String id of the other plugin
     * @param versions: String accepted VersionRange
     * @return PluginDependency optional
     */
    public static PluginDependency optional(String pluginId, String versions) {
        return new PluginDependency(pluginId, versions, true);
    }
}
