package org.fream.plugins.secret_probe;

import org.fream.plugin.PluginEvents;
import org.fream.settings.Setting;
import org.fream.settings.SettingsServiceInterface;

import java.util.List;
import java.util.Map;

/**
 * Code in the package of plugin "secret-probe": calls core services the way a plugin does, no Spring bean
 */
public final class SecretProbe {

    private SecretProbe() {
    }

    /**
     * Reads a setting as the plugin
     * @param settings: SettingsServiceInterface settings service
     * @param key: String setting key
     * @return String value or fallback
     */
    public static String read(SettingsServiceInterface settings, String key) {
        return settings.getSettingValueByKeyOr(key, "fallback");
    }

    /**
     * All settings as the plugin sees them
     * @param settings: SettingsServiceInterface settings service
     * @return List of settings
     */
    public static List<Setting> all(SettingsServiceInterface settings) {
        return settings.findAll();
    }

    /**
     * Publishes an event as the plugin
     * @param events: PluginEvents events service
     * @param type: String event type
     * @param data: Map<String, ?> payload
     */
    public static void publish(PluginEvents events, String type, Map<String, ?> data) {
        events.publish(type, data);
    }
}
