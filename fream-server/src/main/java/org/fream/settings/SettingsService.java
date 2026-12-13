package org.fream.settings;

import org.fream.plugin.PluginCaller;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * Stores settings of core and plugins
 */
@Slf4j
@Service
public class SettingsService implements SettingsServiceInterface {

    private final SettingsRepository settingsRepository;

    public SettingsService(SettingsRepository settingsRepository) {
        this.settingsRepository = settingsRepository;
    }

    /**
     * Setting by key
     * @param key: String key
     * @return Optional setting
     */
    @Override
    public Optional<Setting> findByKey(String key) {
        return settingsRepository.findByKey(key).map(this::forCaller);
    }

    /**
     * Value of a setting
     * @param key: String key
     * @param fallback: String if missing
     * @return String value
     */
    @Override
    public String getSettingValueByKeyOr(String key, String fallback) {
        return findByKey(key)
                .map(Setting::getValue)
                .filter(val -> !val.isBlank())
                .orElseGet(() -> {
                    log.debug("Setting key '{}' not found or empty, returning the fallback", key);
                    return fallback;
                });
    }

    /**
     * Int value of a setting
     * @param key: String key
     * @param fallback: int if missing or invalid
     * @return int value
     */
    @Override
    public int getIntSetting(String key, int fallback) {
        String valStr = getSettingValueByKeyOr(key, String.valueOf(fallback));
        try {
            return Integer.parseInt(valStr);
        } catch (NumberFormatException e) {
            log.warn("Invalid integer format for setting key '{}': {}. Using fallback: {}", key, valStr, fallback);
            return fallback;
        }
    }

    /**
     * Boolean value of a setting
     * @param key: String key
     * @param fallback: boolean if missing
     * @return boolean value
     */
    @Override
    public boolean getBooleanSetting(String key, boolean fallback) {
        String valStr = getSettingValueByKeyOr(key, String.valueOf(fallback));
        return Boolean.parseBoolean(valStr);
    }

    /**
     * Creates a setting or updates its description, value kept
     * @param definition: SettingDefinition
     */
    @Override
    @Transactional
    public void registerDefaultSetting(SettingDefinition definition) {
        String key = definition.key();
        Optional<SettingEntity> existing = settingsRepository.findByKey(key);
        if (existing.isEmpty()) {
            SettingEntity setting = new SettingEntity(definition.name(), key, definition.category(), definition.defaultValue());
            setting.setSecret(definition.secret());
            settingsRepository.save(setting);
            log.info("Registered missing default setting: [{}] {} = {}", definition.category(), key,
                    definition.secret() ? "(secret)" : definition.defaultValue());
            return;
        }
        // A setting that moved to another category, got a new display name or became secret: update those, keep
        // the value
        SettingEntity setting = existing.get();
        if (!java.util.Objects.equals(setting.getName(), definition.name()) || setting.getCategory() != definition.category()
                || !java.util.Objects.equals(setting.getDefaultValue(), definition.defaultValue())
                || setting.isSecret() != definition.secret()) {
            setting.setName(definition.name());
            setting.setCategory(definition.category());
            setting.setDefaultValue(definition.defaultValue());
            setting.setSecret(definition.secret());
            settingsRepository.save(setting);
            log.info("Updated registration of setting {}: [{}] '{}'", key, definition.category(), definition.name());
        }
    }

    /**
     * Sets a value
     * @param key: String key
     * @param newValue: String value
     * @return false for unknown key
     */
    @Override
    @Transactional
    public boolean updateSettingValue(String key, String newValue) {
        Optional<SettingEntity> settingOpt = settingsRepository.findByKey(key);
        if (settingOpt.isPresent()) {
            SettingEntity setting = settingOpt.get();
            setting.setValue(newValue);
            settingsRepository.save(setting);
            return true;
        }
        return false;
    }

    /**
     * All settings as the caller may see them
     * @return List of settings
     */
    @Override
    public List<Setting> findAll() {
        return settingsRepository.findAllByOrderByCategoryAscNameAsc().stream().map(this::forCaller).toList();
    }

    /**
     * Settings of a category
     * @param category: SettingCategory
     * @return List of settings
     */
    @Override
    public List<Setting> findByCategory(SettingCategory category) {
        return settingsRepository.findByCategory(category).stream().map(this::forCaller).toList();
    }

    /**
     * Helper Method: Setting as the caller may see it, secret of another owner reaches a plugin without value
     * @param setting: SettingEntity
     * @return Setting view
     */
    private Setting forCaller(SettingEntity setting) {
        if (!setting.isSecret()) return setting;
        Optional<String> plugin = PluginCaller.of(SERVICES);
        if (plugin.isEmpty() || setting.getKey().startsWith("plugin." + plugin.get() + ".")) return setting;
        log.warn("Plugin {} asked for the secret setting {}: given without value", plugin.get(), setting.getKey());
        return new WithoutValue(setting);
    }

    private static final java.util.Set<Class<?>> SERVICES = java.util.Set.of(SettingsService.class);

    /**
     * A secret setting without its value
     */
    private record WithoutValue(Setting setting) implements Setting {
        public java.util.UUID getId() { return setting.getId(); }
        public String getName() { return setting.getName(); }
        public String getKey() { return setting.getKey(); }
        public String getValue() { return null; }
        public SettingCategory getCategory() { return setting.getCategory(); }
        public String getDefaultValue() { return null; }
        public boolean isSecret() { return true; }
    }
}