package org.fream.settings;

import java.util.UUID;

/**
 * Stored setting as the rest of the backend sees it, stored as SettingEntity
 * Values change through updateSettingValue, new settings declared as SettingDefinition
 */
public interface Setting {

    UUID getId();

    /**
     * Display name in the admin UI
     */
    String getName();

    String getKey();

    String getValue();

    SettingCategory getCategory();

    String getDefaultValue();

    /**
     * Key, token or password, see SettingDefinition secret
     */
    boolean isSecret();
}
