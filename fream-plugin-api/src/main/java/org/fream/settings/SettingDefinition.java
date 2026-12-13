package org.fream.settings;

/**
 * Setting as a SettingsContributor declares it
 * Created with the default on start if missing, name, category, default and secret mark updated, value kept
 * @param name: String display name in the admin UI
 * @param key: String unique key, e.g. api_game_igdb_enabled
 * @param category: SettingCategory group on the settings page
 * @param defaultValue: String value of a new setting
 * @param secret: boolean key, token or password, API never sends the value, only core and owning plugin read it
 */
public record SettingDefinition(String name, String key, SettingCategory category, String defaultValue, boolean secret) {

    /**
     * Setting that is not secret
     * @param name: String display name
     * @param key: String unique key
     * @param category: SettingCategory group
     * @param defaultValue: String value of a new setting
     */
    public SettingDefinition(String name, String key, SettingCategory category, String defaultValue) {
        this(name, key, category, defaultValue, false);
    }

    /**
     * Secret setting, see secret
     * @param name: String display name
     * @param key: String unique key
     * @param category: SettingCategory group
     * @param defaultValue: String value of a new setting
     * @return SettingDefinition marked secret
     */
    public static SettingDefinition secret(String name, String key, SettingCategory category, String defaultValue) {
        return new SettingDefinition(name, key, category, defaultValue, true);
    }
}
