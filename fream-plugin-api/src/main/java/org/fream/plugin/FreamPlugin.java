package org.fream.plugin;

/**
 * A plugin, Spring bean in the plugin package, see PluginDescriptor id
 * Server finds all of them on start
 */
public interface FreamPlugin {

    /**
     * Descriptor of the plugin
     * @return PluginDescriptor with id, version and requirements
     */
    PluginDescriptor descriptor();

    /**
     * Called on enable, after the start with dependencies first or when an admin switches it on
     */
    default void onEnable() {
    }

    /**
     * Called when an admin switches the plugin or a plugin it needs off
     */
    default void onDisable() {
    }
}
