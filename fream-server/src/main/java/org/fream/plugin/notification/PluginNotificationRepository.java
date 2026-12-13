package org.fream.plugin.notification;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

/**
 * Deleting goes through the entities, not a bulk query, so the rows of the text tables go with them
 */
public interface PluginNotificationRepository extends JpaRepository<PluginNotificationEntity, UUID> {

    /**
     * Notifications of a user, oldest first
     * @param userId: UUID user
     * @return List of notifications
     */
    List<PluginNotificationEntity> findByUserIdOrderByCreatedAtAsc(UUID userId);

    /**
     * Notifications of a plugin
     * @param pluginId: String plugin
     * @return List of notifications
     */
    List<PluginNotificationEntity> findByPluginId(String pluginId);

    /**
     * Notifications of a user
     * @param userId: UUID user
     * @return List of notifications
     */
    List<PluginNotificationEntity> findByUserId(UUID userId);
}
