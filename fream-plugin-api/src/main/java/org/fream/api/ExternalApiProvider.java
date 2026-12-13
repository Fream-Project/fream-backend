package org.fream.api;

import org.fream.settings.SettingCategory;
import org.fream.settings.SettingDefinition;
import org.fream.settings.SettingsContributor;

import java.util.List;

/**
 * Interface for API Provider Setup
 * Extends SettingsContributor so every API domain registers settings the same way
 */
public interface ExternalApiProvider extends SettingsContributor {

    /**
     * Name of the provider
     * @return String unique provider name
     */
    String getProviderName();

    /**
     * Domain of the provider
     * @return ApiDomain like GAME or GIF
     */
    ApiDomain getDomain();

    /**
     * Initializes the provider with the current settings
     */
    void initialize();

    /**
     * Provider ready to use
     * @return true after a successful initialize
     */
    boolean isInitialized();

    /**
     * Provider switched on in the settings
     * @return true if enabled
     */
    boolean isEnabled();

    /**
     * Setting key of the enabled toggle, e.g. api_game_igdb_enabled
     * @return String setting key
     */
    default String getEnabledSettingKey() {
        return "api_" + getDomain().name().toLowerCase() + "_" + getProviderName().toLowerCase() + "_enabled";
    }

    /**
     * Registers the enabled toggle automatically
     * @return List with the enabled setting
     */
    @Override
    default List<SettingDefinition> getInitialSettings() {
        return List.of(
                new SettingDefinition(
                        getDomain().name() + " API: " + getProviderName() + " Enabled",
                        getEnabledSettingKey(),
                        SettingCategory.API,
                        "true"
                )
        );
    }
}
