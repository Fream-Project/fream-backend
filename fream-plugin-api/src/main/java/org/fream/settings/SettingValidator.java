package org.fream.settings;

import java.util.Optional;

/**
 * Checks a new value for the settings of a feature before saving, e.g. a valid CIDR subnet
 * Spring bean next to the SettingsContributor of the feature
 */
public interface SettingValidator {

    /**
     * Validator is responsible for the key
     * @param key: String setting key
     * @return true if responsible
     */
    boolean supports(String key);

    /**
     * Checks a value
     * @param key: String setting key
     * @param value: String new value
     * @return Optional reason for rejecting, empty when valid
     */
    Optional<String> validate(String key, String value);
}
