package org.fream.config;

import org.fream.mediamanagement.MediaCategory;
import org.fream.settings.SettingCategory;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * Database columns of the extensible value types store their names
 */
public final class OpenValueConverters {

    private OpenValueConverters() {
    }

    /**
     * MediaCategory column as name
     */
    @Converter(autoApply = true)
    public static class MediaCategoryConverter implements AttributeConverter<MediaCategory, String> {
        /**
         * Name of the value
         * @param value: MediaCategory
         * @return String name, null stays null
         */
        @Override
        public String convertToDatabaseColumn(MediaCategory value) {
            return value == null ? null : value.name();
        }

        /**
         * Value of a stored name
         * @param name: String stored name
         * @return MediaCategory, null stays null
         */
        @Override
        public MediaCategory convertToEntityAttribute(String name) {
            return name == null ? null : MediaCategory.of(name);
        }
    }

    /**
     * SettingCategory column as name
     */
    @Converter(autoApply = true)
    public static class SettingCategoryConverter implements AttributeConverter<SettingCategory, String> {
        /**
         * Name of the value
         * @param value: SettingCategory
         * @return String name, null stays null
         */
        @Override
        public String convertToDatabaseColumn(SettingCategory value) {
            return value == null ? null : value.name();
        }

        /**
         * Value of a stored name, unknown names like of a removed plugin become GENERAL instead of breaking the settings page
         * @param name: String stored name
         * @return SettingCategory, null stays null
         */
        @Override
        public SettingCategory convertToEntityAttribute(String name) {
            if (name == null) return null;
            try {
                return SettingCategory.of(name);
            } catch (IllegalArgumentException e) {
                return SettingCategory.GENERAL;
            }
        }
    }
}
