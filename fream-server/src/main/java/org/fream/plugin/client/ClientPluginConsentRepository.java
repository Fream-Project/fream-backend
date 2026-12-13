package org.fream.plugin.client;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository of the user consents to client plugins
 */
public interface ClientPluginConsentRepository extends JpaRepository<ClientPluginConsentEntity, UUID> {

    /**
     * Consents of a user
     * @param userId: UUID user
     * @return List of consents
     */
    List<ClientPluginConsentEntity> findByUserId(UUID userId);

    /**
     * Consent of a user to a plugin
     * @param userId: UUID user
     * @param pluginId: String plugin
     * @return Optional consent
     */
    Optional<ClientPluginConsentEntity> findByUserIdAndPluginId(UUID userId, String pluginId);
}
