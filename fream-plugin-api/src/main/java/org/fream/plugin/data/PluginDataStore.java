package org.fream.plugin.data;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Key value store of one plugin, no own tables needed
 * Text values like JSON in collections, deleted with the plugin data
 * Collection 1 to 100 and key 1 to 200 characters without control characters, value up to MAX_VALUE_CHARS, not null
 * Violations throw IllegalArgumentException
 */
public interface PluginDataStore {

    /**
     * Maximal value length
     */
    int MAX_VALUE_CHARS = 1_000_000;

    /**
     * Plugin of the store
     * @return String plugin id
     */
    String pluginId();

    /**
     * Value of a key
     * @param collection: String collection name
     * @param key: String key
     * @return Optional value
     */
    Optional<String> get(String collection, String key);

    /**
     * Creates or replaces a value
     * @param collection: String collection name
     * @param key: String key
     * @param value: String value
     */
    void put(String collection, String key, String value);

    /**
     * Deletes a value
     * @param collection: String collection name
     * @param key: String key
     * @return false if there was nothing to delete
     */
    boolean delete(String collection, String key);

    /**
     * Keys of a collection
     * @param collection: String collection name
     * @return List of keys, sorted
     */
    List<String> keys(String collection);

    /**
     * All entries of a collection
     * @param collection: String collection name
     * @return Map key to value, sorted by key
     */
    Map<String, String> all(String collection);

    /**
     * Deletes a collection
     * @param collection: String collection name
     * @return int number of deleted entries
     */
    int deleteCollection(String collection);
}
