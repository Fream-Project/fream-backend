package org.fream.settings;

import java.util.List;

/**
 * Interface for Settings Contribution Classes
 * Add Settings to the Database
 */
public interface SettingsContributor {
    /**
     * Settings this contributor declares
     * @return List of setting definitions
     */
    List<SettingDefinition> getInitialSettings();
}