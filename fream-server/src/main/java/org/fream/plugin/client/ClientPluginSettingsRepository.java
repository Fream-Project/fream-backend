package org.fream.plugin.client;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

/**
 * Repository of the user settings of client plugins
 */
public interface ClientPluginSettingsRepository extends JpaRepository<ClientPluginSettingsEntity, UUID> {

    /**
     * Settings of a user for a plugin
     * @param userId: UUID user
     * @param pluginId: String plugin
     * @return Optional settings
     */
    Optional<ClientPluginSettingsEntity> findByUserIdAndPluginId(UUID userId, String pluginId);
}
