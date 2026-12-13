package org.fream.user;

import org.fream.events.CoreEvents;
import org.fream.events.FreamEvents;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Service for managing OwningGame entities
 */
@Service
@Slf4j
public class OwningGameService implements OwningGameServiceInterface {

    private final FreamEvents events;

    private final OwningGameRepository owningGameRepository;

    public OwningGameService(OwningGameRepository owningGameRepository,
                             FreamEvents events) {
        this.events = events;
        this.owningGameRepository = owningGameRepository;
    }

    /**
     * Find all OwningGame entities by user UUID
     * @param userUUID: UUID of the user whose owning games are looked for
     * @return List of OwningGame entities owned by the user
     */
    @Override
    public List<OwningGame> findByUserUUID(UUID userUUID) {
        return List.copyOf(this.owningGameRepository.findByUserUUID(userUUID));
    }

    /**
     * Find an OwningGame entity by its ID
     * @param id: UUID of the OwningGame entity
     * @return Optional with OwningGame entity, empty -> not found
     */
    @Override
    public Optional<OwningGame> findById(UUID id) {
        return this.owningGameRepository.findById(id).map(OwningGame.class::cast);
    }

    /**
     * Save an OwningGame entity to the repository
     * @param owningGame OwningGame entity to be saved
     */
    @Override
    public void save(OwningGame owningGame) {
        if (!(owningGame instanceof OwningGameEntity entity)) {
            throw new IllegalArgumentException("Owned game " + owningGame.getId() + " was not loaded by the OwningGameService");
        }
        boolean created = entity.getId() == null;
        owningGameRepository.save(entity);
        if (created) {
            events.publish(new CoreEvents.GameOwned(entity.getUserUUID(), entity.getGameUUID()));
        }
    }
}
