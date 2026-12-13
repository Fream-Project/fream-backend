package org.fream.gamemanagement.database.platform;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

/**
 * Repository of {@link PlatformEntity}.
 */
public interface PlatformRepository extends JpaRepository<PlatformEntity, UUID> {

    /**
     * Platform by name, case ignored
     * @param name: String name
     * @return Optional platform
     */
    Optional<PlatformEntity> findByNameIgnoreCase(String name);
}
