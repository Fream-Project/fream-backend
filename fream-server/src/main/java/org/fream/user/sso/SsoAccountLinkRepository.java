package org.fream.user.sso;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository for SsoAccountLinkEntity
 */
@Repository
public interface SsoAccountLinkRepository extends JpaRepository<SsoAccountLinkEntity, UUID> {
    /**
     * Link of an external account
     * @param providerId: UUID provider
     * @param externalSubjectId: String sub
     * @return Optional link
     */
    Optional<SsoAccountLinkEntity> findByProviderIdAndExternalSubjectId(UUID providerId, String externalSubjectId);
    /**
     * Links of a user
     * @param internalUserId: UUID user
     * @return List of links
     */
    List<SsoAccountLinkEntity> findByInternalUserId(UUID internalUserId);
    /**
     * Deletes the links of a provider
     * @param providerId: UUID provider
     */
    void deleteByProviderId(UUID providerId);
    /**
     * Deletes the links of a user
     * @param internalUserId: UUID user
     */
    void deleteByInternalUserId(UUID internalUserId);
}