package org.fream.settings;

import java.util.List;
import java.util.Optional;

/**
 * Public operations of SettingsService for controllers, services and plugins
 * Plugins read secret values only of their own settings plugin.<id>.*, other secrets come without value
 * Core reads all of them
 */
public interface SettingsServiceInterface {

    /**
     * Setting by key
     * @param key: String setting key
     * @return Optional setting
     */
    Optional<Setting> findByKey(String key);

    /**
     * Value of a setting
     * @param key: String setting key
     * @param fallback: String value when missing or not readable
     * @return String value or fallback
     */
    String getSettingValueByKeyOr(String key, String fallback);

    /**
     * Value as int
     * @param key: String setting key
     * @param fallback: int value when missing or no number
     * @return int value or fallback
     */
    int getIntSetting(String key, int fallback);

    /**
     * Value as boolean
     * @param key: String setting key
     * @param fallback: boolean value when missing
     * @return boolean value or fallback
     */
    boolean getBooleanSetting(String key, boolean fallback);

    /**
     * Creates the setting with its default if missing, else updates name, category, default and secret mark
     * @param definition: SettingDefinition to register
     */
    void registerDefaultSetting(SettingDefinition definition);

    /**
     * Changes a value after the validators accepted it
     * @param key: String setting key
     * @param newValue: String new value
     * @return true if saved
     */
    boolean updateSettingValue(String key, String newValue);

    /**
     * All settings
     * @return List of settings
     */
    List<Setting> findAll();

    /**
     * Settings of a group
     * @param category: SettingCategory group
     * @return List of settings
     */
    List<Setting> findByCategory(SettingCategory category);
}
