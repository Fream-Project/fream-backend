package org.fream.user.sso;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository for SsoProviderEntity
 */
@Repository
public interface SsoProviderRepository extends JpaRepository<SsoProviderEntity, UUID> {
    /**
     * Enabled providers
     * @return List of providers
     */
    List<SsoProviderEntity> findByEnabledTrue();
    /**
     * Provider by name, case ignored
     * @param name: String
     * @return Optional provider
     */
    Optional<SsoProviderEntity> findByNameIgnoreCase(String name);
    /**
     * Name taken, case ignored
     * @param name: String
     * @return true if taken
     */
    boolean existsByNameIgnoreCase(String name);
}