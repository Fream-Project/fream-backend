package org.fream.settings;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository for managing {@link Setting} entities
 */
@Repository
public interface SettingsRepository extends JpaRepository<SettingEntity, UUID> {

    /**
     * Setting by key
     * @param key: String key
     * @return Optional setting
     */
    Optional<SettingEntity> findByKey(String key);

    /**
     * Settings of a category
     * @param category: SettingCategory
     * @return List of settings
     */
    List<SettingEntity> findByCategory(SettingCategory category);

    /**
     * All settings by category and name
     * @return List of settings
     */
    List<SettingEntity> findAllByOrderByCategoryAscNameAsc();

    /**
     * Deletes the settings whose key starts with prefix, except keep. @return number deleted
     */
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("DELETE FROM SettingEntity s WHERE s.key LIKE CONCAT(:prefix, '%') AND s.key <> :keep")
    int deleteByKeyPrefixExcept(@org.springframework.data.repository.query.Param("prefix") String prefix,
                                @org.springframework.data.repository.query.Param("keep") String keep);
}