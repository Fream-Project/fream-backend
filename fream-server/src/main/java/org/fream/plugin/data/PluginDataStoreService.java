package org.fream.plugin.data;

import org.fream.plugin.PluginChecks;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The plugins' key-value stores, table plugin_data, every call runs in its own transaction
 */
@Service
public class PluginDataStoreService implements PluginDataStores {

    private final PluginDataRepository repository;
    private final TransactionTemplate transaction;
    /**
     * Writes of the same key serialized, parallel first writes would both insert and one hits the unique constraint
     * Fixed number of locks chosen by hash, memory does not grow with the keys
     */
    private final Object[] writeLocks = new Object[64];

    public PluginDataStoreService(PluginDataRepository repository, TransactionTemplate transaction) {
        this.repository = repository;
        this.transaction = transaction;
        for (int i = 0; i < writeLocks.length; i++) {
            writeLocks[i] = new Object();
        }
    }

    /**
     * Helper Method: Lock of a key
     * @param pluginId: String plugin
     * @param collection: String collection
     * @param key: String key
     * @return Object lock
     */
    private Object lockFor(String pluginId, String collection, String key) {
        return writeLocks[Math.floorMod((pluginId + "\u0000" + collection + "\u0000" + key).hashCode(), writeLocks.length)];
    }

    /**
     * Data store of a plugin
     * @param pluginId: String valid plugin id
     * @return PluginDataStore
     */
    @Override
    public PluginDataStore forPlugin(String pluginId) {
        if (pluginId == null || !PluginChecks.ID.matcher(pluginId).matches()) {
            throw new IllegalArgumentException("Invalid plugin id: " + pluginId);
        }
        return new Store(pluginId);
    }

    /**
     * Number of entries of a plugin, for the plugin menu
     */
    public long count(String pluginId) {
        return repository.countByPluginId(pluginId);
    }

    /**
     * Deletes all entries of a plugin. @return number deleted
     */
    public int deleteAll(String pluginId) {
        Integer deleted = transaction.execute(_ -> repository.deleteAllOfPlugin(pluginId));
        return deleted == null ? 0 : deleted;
    }

    /**
     * Helper Method: Checked collection or key name
     * @param what: String name for the message
     * @param value: String name
     * @param max: int maximum length
     * @return String value
     * @throws IllegalArgumentException empty or too long
     */
    private static String name(String what, String value, int max) {
        if (value == null || value.isEmpty() || value.length() > max) {
            throw new IllegalArgumentException(what + " must have 1-" + max + " characters: " + value);
        }
        if (value.chars().anyMatch(Character::isISOControl) || !value.equals(value.strip())) {
            throw new IllegalArgumentException(what + " must not contain control characters or surrounding blanks");
        }
        return value;
    }

    /**
     * Data store bound to one plugin
     */
    private final class Store implements PluginDataStore {

        private final String pluginId;

        private Store(String pluginId) {
            this.pluginId = pluginId;
        }

        /**
         * Plugin of the store
         * @return String plugin
         */
        @Override
        public String pluginId() {
            return pluginId;
        }

        /**
         * Value of a key
         * @param collection: String collection
         * @param key: String key
         * @return Optional value
         */
        @Override
        public Optional<String> get(String collection, String key) {
            return repository.findByPluginIdAndCollectionAndKey(pluginId, name("Collection", collection, 100), name("Key", key, 200))
                    .map(PluginDataEntity::getValue);
        }

        /**
         * Sets a value, created if missing
         * @param collection: String collection
         * @param key: String key
         * @param value: String value
         */
        @Override
        public void put(String collection, String key, String value) {
            String c = name("Collection", collection, 100);
            String k = name("Key", key, 200);
            if (value == null) {
                throw new IllegalArgumentException("Value must not be null (use delete)");
            }
            if (value.length() > MAX_VALUE_CHARS) {
                throw new IllegalArgumentException("Value too long: " + value.length() + " > " + MAX_VALUE_CHARS + " characters");
            }
            synchronized (lockFor(pluginId, c, k)) {
                transaction.executeWithoutResult(_ -> {
                    PluginDataEntity entry = repository.findByPluginIdAndCollectionAndKey(pluginId, c, k).orElseGet(() -> {
                        PluginDataEntity e = new PluginDataEntity();
                        e.setPluginId(pluginId);
                        e.setCollection(c);
                        e.setKey(k);
                        return e;
                    });
                    entry.setValue(value);
                    entry.setUpdatedAt(LocalDateTime.now().truncatedTo(ChronoUnit.MICROS));
                    repository.save(entry);
                });
            }
        }

        /**
         * Deletes a key
         * @param collection: String collection
         * @param key: String key
         * @return true if it existed
         */
        @Override
        public boolean delete(String collection, String key) {
            String c = name("Collection", collection, 100);
            String k = name("Key", key, 200);
            Boolean deleted = transaction.execute(_ -> repository.findByPluginIdAndCollectionAndKey(pluginId, c, k)
                    .map(e -> {
                        repository.delete(e);
                        return true;
                    }).orElse(false));
            return Boolean.TRUE.equals(deleted);
        }

        /**
         * Keys of a collection
         * @param collection: String collection
         * @return List sorted
         */
        @Override
        public List<String> keys(String collection) {
            return repository.findByPluginIdAndCollectionOrderByKeyAsc(pluginId, name("Collection", collection, 100))
                    .stream().map(PluginDataEntity::getKey).toList();
        }

        /**
         * Entries of a collection
         * @param collection: String collection
         * @return Map key to value, sorted
         */
        @Override
        public Map<String, String> all(String collection) {
            Map<String, String> result = new LinkedHashMap<>();
            for (PluginDataEntity e : repository.findByPluginIdAndCollectionOrderByKeyAsc(pluginId, name("Collection", collection, 100))) {
                result.put(e.getKey(), e.getValue());
            }
            return result;
        }

        /**
         * Deletes a collection
         * @param collection: String collection
         * @return int deleted entries
         */
        @Override
        public int deleteCollection(String collection) {
            String c = name("Collection", collection, 100);
            Integer deleted = transaction.execute(_ -> repository.deleteCollection(pluginId, c));
            return deleted == null ? 0 : deleted;
        }
    }
}
