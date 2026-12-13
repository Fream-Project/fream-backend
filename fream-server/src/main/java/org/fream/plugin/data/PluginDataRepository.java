package org.fream.plugin.data;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository of the key value data of plugins
 */
public interface PluginDataRepository extends JpaRepository<PluginDataEntity, UUID> {

    /**
     * Entry by key
     * @param pluginId: String plugin
     * @param collection: String collection
     * @param key: String key
     * @return Optional entry
     */
    Optional<PluginDataEntity> findByPluginIdAndCollectionAndKey(String pluginId, String collection, String key);

    /**
     * Entries of a collection by key
     * @param pluginId: String plugin
     * @param collection: String collection
     * @return List of entries
     */
    List<PluginDataEntity> findByPluginIdAndCollectionOrderByKeyAsc(String pluginId, String collection);

    /**
     * Deletes a collection
     * @param pluginId: String plugin
     * @param collection: String collection
     * @return int deleted entries
     */
    @Modifying
    @Query("DELETE FROM PluginDataEntity d WHERE d.pluginId = :pluginId AND d.collection = :collection")
    int deleteCollection(@Param("pluginId") String pluginId, @Param("collection") String collection);

    /**
     * Deletes all data of a plugin
     * @param pluginId: String plugin
     * @return int deleted entries
     */
    @Modifying
    @Query("DELETE FROM PluginDataEntity d WHERE d.pluginId = :pluginId")
    int deleteAllOfPlugin(@Param("pluginId") String pluginId);

    /**
     * Number of entries of a plugin
     * @param pluginId: String plugin
     * @return long count
     */
    long countByPluginId(String pluginId);
}
