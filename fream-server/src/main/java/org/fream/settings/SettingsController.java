package org.fream.settings;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Rest Controller for settings
 */
@Slf4j
@RestController
@RequestMapping("/api/settings")
@PreAuthorize("isAuthenticated()")
public class SettingsController {

    private final org.fream.permission.PermissionService permissions;
    private final org.fream.authentication.JwtAuthenticationFilter auth;

    private final SettingsServiceInterface settingsService;
    private final ApplicationEventPublisher eventPublisher;
    private final List<SettingValidator> validators;

    public SettingsController(SettingsServiceInterface settingsService, ApplicationEventPublisher eventPublisher,
                              List<SettingValidator> validators,
            org.fream.permission.PermissionService permissions,
            org.fream.authentication.JwtAuthenticationFilter auth) {
        this.permissions = permissions;
        this.auth = auth;
        this.settingsService = settingsService;
        this.eventPublisher = eventPublisher;
        this.validators = validators;
    }

    /**
     * Returns all settings in a Map
     * @return ResponseEntity: Map of all settings
     */
    @GetMapping("/get")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_SETTINGS)
    public ResponseEntity<?> getAllSettings() {
        List<Setting> allSettings = settingsService.findAll();
        Map<String, Map<String, Map<String, Object>>> ret = new LinkedHashMap<>();

        for (Setting setting : allSettings) {
            SettingCategory category = setting.getCategory() != null ? setting.getCategory() : SettingCategory.GENERAL;

            ret.computeIfAbsent(category.toString(), _ -> new LinkedHashMap<>())
                    .put(setting.getId().toString(), view(setting));
        }

        return ResponseEntity.ok(ret);
    }

    /**
     * A setting for the admin UI, a secret one comes without value and default, only whether it is set
     */
    public static Map<String, Object> view(Setting setting) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", setting.getName() != null ? setting.getName() : "");
        m.put("key", setting.getKey());
        boolean secret = setting.isSecret();
        m.put("value", secret || setting.getValue() == null ? "" : setting.getValue());
        m.put("defaultValue", secret || setting.getDefaultValue() == null ? "" : setting.getDefaultValue());
        m.put("secret", secret);
        if (secret) m.put("isSet", setting.getValue() != null && !setting.getValue().isBlank());
        return m;
    }

    /**
     * Sets a setting to a new value
     * @param key Setting Key
     * @param value Setting Value
     * @return ResponseEntity: Status of the setting update
     */
    @PostMapping("/set")
    public ResponseEntity<?> setSetting(@RequestParam String key, @RequestParam String value,
                                        jakarta.servlet.http.HttpServletRequest request) {
        // Settings of a plugin, its configuration behind the gear icon also for plugin managers, its on/off switch
        // goes through the plugin menu
        boolean pluginSetting = key.startsWith("plugin.") && !key.endsWith(".enabled");
        boolean allowed = org.fream.permission.CurrentUser.has(org.fream.permission.CorePermissions.ADMIN_SETTINGS)
                || (pluginSetting && org.fream.permission.CurrentUser.has(org.fream.permission.CorePermissions.ADMIN_PLUGINS));
        if (!allowed) {
            throw new org.fream.permission.PermissionException("PERMISSION_DENIED",
                    "You are missing the permission: Manage settings", org.fream.permission.CorePermissions.ADMIN_SETTINGS);
        }
        Optional<Setting> settingOpt = settingsService.findByKey(key);

        if (settingOpt.isPresent()) {
            for (SettingValidator validator : validators) {
                if (validator.supports(key)) {
                    Optional<String> problem = validator.validate(key, value);
                    if (problem.isPresent()) {
                        log.warn("Rejected value for setting {}: {}", key, problem.get());
                        return ResponseEntity.badRequest().body(problem.get());
                    }
                }
            }
            Setting setting = settingOpt.get();
            settingsService.updateSettingValue(key, value);

            // The value of a secret stays here, listeners read it from the service if they need it
            eventPublisher.publishEvent(new SettingUpdatedEvent(setting.getKey(), setting.isSecret() ? null : value,
                    setting.getCategory()));

            return ResponseEntity.ok(setting.isSecret() ? key + " has been set" : key + " has been set to " + value);
        } else {
            log.error("Setting with key: {} not found", key);
            return ResponseEntity.status(404).body("Setting with key: " + key + " not found");
        }
    }
}