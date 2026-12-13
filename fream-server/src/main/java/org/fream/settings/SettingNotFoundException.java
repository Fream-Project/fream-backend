package org.fream.settings;

/**
 * Exception for not found Settings
 */
public class SettingNotFoundException extends Exception {
    public SettingNotFoundException(String damagedException) {
        super("Error: " + damagedException + " not present!");

    }
}
