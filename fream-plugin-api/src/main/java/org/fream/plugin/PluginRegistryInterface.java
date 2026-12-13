package org.fream.plugin;

import java.util.List;
import java.util.Optional;

/**
 * Plugins of this server, plugins check with it whether optional dependencies run
 */
public interface PluginRegistryInterface {

    /**
     * All plugins found, rejected ones too
     * @return List of plugins
     */
    List<PluginInfo> findAll();

    /**
     * Plugin by id
     * @param pluginId: String id of the plugin
     * @return Optional plugin
     */
    Optional<PluginInfo> find(String pluginId);

    /**
     * Plugin runs
     * @param pluginId: String id of the plugin
     * @return true if enabled
     */
    boolean isEnabled(String pluginId);

    /**
     * Rights of the core and all plugins incl plugin.<id>.use, for the role system
     * @return List of rights
     */
    List<PermissionDefinition> allPermissions();
}
