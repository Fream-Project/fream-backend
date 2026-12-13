package org.fream.plugin;

/**
 * Number roles and personal adjustments set per user, e.g. the largest chat attachment
 * Plugins name theirs plugin.<id>.<name>
 * @param key: String unique key, e.g. chat.attachment_mb
 * @param name: String display name in the admin UI
 * @param description: String what it limits
 * @param defaultValue: long value when no role or adjustment sets one, UNLIMITED for no limit
 * @param unit: String unit for the admin UI, e.g. MB, may be empty
 */
public record LimitDefinition(String key, String name, String description, long defaultValue, String unit) {

    /**
     * No limit
     */
    public static final long UNLIMITED = -1;
}
