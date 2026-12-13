package org.fream.settings;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * Initializer for Settings
 */
@Slf4j
@Configuration
public class SettingsInitializer {

    /**
     * Bean to initialize the Settings
     * @param settingsService SettingsService to register the Settings
     * @param contributors List of SettingsContributors to get the initial Settings from
     * @return CommandLineRunner to initialize the Settings
     */
    @Bean
    public CommandLineRunner initSettings(SettingsServiceInterface settingsService, List<SettingsContributor> contributors) {
        return _ -> {
            for (SettingsContributor contributor : contributors) {
                for (SettingDefinition setting : contributor.getInitialSettings()) {
                    settingsService.registerDefaultSetting(setting);
                }
            }
        };
    }
}
