package org.fream.settings;

import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Core Settings
 */
@Component
public class CoreSettingsContributor implements SettingsContributor {

    @Override
    public List<SettingDefinition> getInitialSettings() {
        return List.of(
                // Scanning Confidence Level
                new SettingDefinition("Confidence Level Scanning (Percentage)", "needed_confidence_level", SettingCategory.LIBRARY, "90"),

                // Root Storage Path
                new SettingDefinition("Fream Metadata Path", "fream_data_root_path", SettingCategory.LIBRARY, "/opt/fream/data"),

                // Limits per user, past saves, attachment sizes are role limits now, Roles page
                new SettingDefinition("Registration with name and password open (true/false)", "registration_enabled", SettingCategory.GENERAL, "true"),
                new SettingDefinition("Max size of a plugin's media file (MB)", "plugin_media_max_mb", SettingCategory.PLUGINS, "50"),
                new SettingDefinition("Max size of a plugin jar (MB)", "plugin_upload_max_mb", SettingCategory.PLUGINS, "100"),
                new SettingDefinition("Max size of a plugin's client part (MB)", org.fream.plugin.client.ClientManifest.Limits.CLIENT_MAX_MB,
                        SettingCategory.PLUGINS, String.valueOf(org.fream.plugin.client.ClientManifest.Limits.DEFAULT_CLIENT_MB)),
                new SettingDefinition("Max size of a plugin's native program (MB)", org.fream.plugin.client.ClientManifest.Limits.NATIVE_MAX_MB,
                        SettingCategory.PLUGINS, String.valueOf(org.fream.plugin.client.ClientManifest.Limits.DEFAULT_NATIVE_MB)),
                new SettingDefinition("Max size of a plugin repository's catalog (MB)", org.fream.plugin.launch.PluginRepositoryService.CATALOG_MAX_MB,
                        SettingCategory.PLUGINS, String.valueOf(org.fream.plugin.launch.PluginRepositoryService.DEFAULT_CATALOG_MB)),

                // Main Game API Provider Selection Setting
                new SettingDefinition("Main Game API Provider", "main_game_api_provider", SettingCategory.API, "IGDB")

        );
    }
}