package org.fream.settings;

import com.fasterxml.jackson.annotation.JsonCreator;
import org.fream.api.OpenValue;

import java.util.List;

/**
 * Group of a setting on the settings page
 * Core values are constants, plugins use plugin.<id>[.<name>]
 */
public final class SettingCategory extends OpenValue {

    private static final Registry<SettingCategory> REGISTRY = new Registry<>("SettingCategory", false, name -> new SettingCategory(name, false));

    public static final SettingCategory API = REGISTRY.core(new SettingCategory("API", true));
    public static final SettingCategory LIBRARY = REGISTRY.core(new SettingCategory("LIBRARY", true));
    public static final SettingCategory GENERAL = REGISTRY.core(new SettingCategory("GENERAL", true));
    public static final SettingCategory MULTIPLAYER = REGISTRY.core(new SettingCategory("MULTIPLAYER", true));
    public static final SettingCategory PLUGINS = REGISTRY.core(new SettingCategory("PLUGINS", true));

    private SettingCategory(String name, boolean core) {
        super(name, core);
    }

    /**
     * Value of a name
     * @param name: String core constant or plugin value name
     * @return SettingCategory instance for the name
     * @throws IllegalArgumentException unknown core name or no plugin form
     */
    @JsonCreator
    public static SettingCategory of(String name) {
        return REGISTRY.of(name);
    }

    /**
     * Settings group of a plugin
     * @param pluginId: String id of the plugin
     * @return SettingCategory plugin.<id>
     */
    public static SettingCategory forPlugin(String pluginId) {
        return of("plugin." + pluginId);
    }

    /**
     * All known values
     * @return List of core values, then plugin values used so far
     */
    public static List<SettingCategory> values() {
        return REGISTRY.values();
    }
}
