package org.fream.user;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Public operations of {@link OwningGameService} for controllers, services and plugins
 */
public interface OwningGameServiceInterface {

    /**
     * Find all OwningGame entities by user UUID
     * @param userUUID: UUID of the user whose owning games are looked for
     * @return List of OwningGame entities owned by the user
     */
    List<OwningGame> findByUserUUID(UUID userUUID);

    /**
     * Find an OwningGame entity by its ID
     * @param id: UUID of the OwningGame entity
     * @return Optional with OwningGame entity, empty -> not found
     */
    Optional<OwningGame> findById(UUID id);

    /**
     * Save an OwningGame entity to the repository
     * @param owningGame OwningGame entity to be saved
     */
    void save(OwningGame owningGame);
}
