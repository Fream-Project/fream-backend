package org.fream.settings;

/**
 * Event for when a Setting is updated
 * @param key Key of the updated Setting
 * @param value New Value of the updated Setting, null for a secret setting
 * @param category Category of the updated Setting
 */
public record SettingUpdatedEvent(String key, String value, SettingCategory category) {}