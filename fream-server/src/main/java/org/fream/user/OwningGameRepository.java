package org.fream.user;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

/**
 * Repository for managing OwningGameEntity entities
 */
public interface OwningGameRepository extends JpaRepository<OwningGameEntity, UUID> {

    /**
     * Games a user owns
     * @param userUUID: UUID user
     * @return List of ownerships
     */
    List<OwningGameEntity> findByUserUUID(UUID userUUID);
}
