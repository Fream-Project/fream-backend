package org.fream.plugin.data;

import org.fream.plugin.*;
import org.fream.settings.SettingsRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * "Delete the plugin's data": its schema, all its tables and its migration history, its key-value entries and its
 * settings, except the on/off switch, only while the plugin does not run, its code stays installed
 */
@Slf4j
@Service
public class PluginDataDeletionService {

    private final DataSource dataSource;
    private final PluginRegistry registry;
    private final PluginDataStoreService dataStores;
    private final SettingsRepository settingsRepository;
    private final TransactionTemplate transaction;
    private final org.fream.mediamanagement.MediaServiceInterface mediaService;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final org.fream.plugin.notification.PluginNotificationService notifications;

    public PluginDataDeletionService(DataSource dataSource, PluginRegistry registry, PluginDataStoreService dataStores,
                                     SettingsRepository settingsRepository, TransactionTemplate transaction,
                                     org.fream.mediamanagement.MediaServiceInterface mediaService,
                                     org.springframework.jdbc.core.JdbcTemplate jdbc,
                                     org.fream.plugin.notification.PluginNotificationService notifications) {
        this.dataSource = dataSource;
        this.registry = registry;
        this.dataStores = dataStores;
        this.settingsRepository = settingsRepository;
        this.transaction = transaction;
        this.mediaService = mediaService;
        this.jdbc = jdbc;
        this.notifications = notifications;
    }

    /**
     * @return what was deleted
     * @throws IllegalArgumentException invalid id
     * @throws IllegalStateException    the plugin is running, switch it off first
     */
    public Map<String, Object> deleteData(String pluginId) throws SQLException {
        if (pluginId == null || !PluginChecks.ID.matcher(pluginId).matches()) {
            throw new IllegalArgumentException("Invalid plugin id: " + pluginId);
        }
        Optional<PluginInfo> info = registry.find(pluginId);
        if (info.isPresent() && (info.get().state() == PluginState.ENABLED
                || info.get().state() == PluginState.WAITING_FOR_DEPENDENCY)) {
            throw new IllegalStateException("Plugin " + pluginId + " is switched on: switch it off before deleting its data");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        try (Connection c = dataSource.getConnection(); Statement s = c.createStatement()) {
            // The id passed the id pattern: the schema name is safe to put into the statement
            String schema = PluginCodeRules.databaseName(PluginSchema.of(pluginId), c.getMetaData().storesUpperCaseIdentifiers());
            s.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
            result.put("schema", schema);
        }
        result.put("dataEntries", dataStores.deleteAll(pluginId));
        // Media of its categories, plugin.<id>.<name>: files and entries
        java.util.List<java.util.UUID> media = jdbc.queryForList("SELECT id FROM media WHERE category LIKE ?",
                java.util.UUID.class, "plugin." + pluginId + ".%");
        for (java.util.UUID id : media) {
            mediaService.deleteMedia(id);
        }
        result.put("media", media.size());
        result.put("notifications", notifications.deleteOfPlugin(pluginId));
        String switchKey = org.fream.plugin.PluginRegistry.enabledSettingKey(pluginId);
        Integer settings = transaction.execute(_ -> settingsRepository.deleteByKeyPrefixExcept("plugin." + pluginId + ".", switchKey));
        result.put("settings", settings == null ? 0 : settings);
        log.info("[Plugins] data of {} deleted: {}", pluginId, result);
        return result;
    }
}
