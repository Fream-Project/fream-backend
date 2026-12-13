package org.fream.plugin.data;

/**
 * Gives each plugin its store, inject it and ask for the own plugin id
 */
public interface PluginDataStores {

    /**
     * Store of a plugin
     * @param pluginId: String id of the plugin
     * @return PluginDataStore of the plugin
     * @throws IllegalArgumentException no valid plugin id
     */
    PluginDataStore forPlugin(String pluginId);
}
