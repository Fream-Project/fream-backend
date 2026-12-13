package org.fream.gamemanagement.database.game;

import org.jspecify.annotations.NonNull;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository of the GameEntity
 */
public interface GameRepository extends JpaRepository<GameEntity, UUID> {

    /**
     * Every game identified with this ID at the provider, several games may share it
     * @param providerName: String Provider Name, case is ignored
     * @param externalId: String External ID at the Provider
     * @return the Game Entities, empty -> No Game Found
     */
    @Query("SELECT DISTINCT g FROM GameEntity g JOIN g.providerIdentifiers p WHERE LOWER(p.providerName) = LOWER(:providerName) AND p.externalId = :externalId")
    List<GameEntity> findAllByProviderIdentifier(@Param("providerName") String providerName, @Param("externalId") String externalId);

    /**
     * Find all Games
     * @return List with GameEntities
     */
    @EntityGraph(attributePaths = {"library"})
    @Query("SELECT g FROM GameEntity g")
    @NonNull List<GameEntity> findAll();

    /**
     * Find Game Entity by its UUID
     * @param id: UUID game id, not null
     * @return Optional<GameEntity> game, empty if not found
     */
    @NonNull Optional<GameEntity> findById(@NonNull UUID id);

    /**
     * Number of games of a platform
     * @param platformId: UUID platform
     * @return long count
     */
    long countByPlatformId(UUID platformId);
}
