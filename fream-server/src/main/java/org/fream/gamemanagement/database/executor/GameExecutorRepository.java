package org.fream.gamemanagement.database.executor;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.UUID;

/**
 * Interface for GameExecutorEntity
 */
public interface GameExecutorRepository extends JpaRepository<GameExecutorEntity, UUID> {
    /**
     * Deletes an executor
     * @param id: UUID of the executor
     */
    void removeById(UUID id);

    /**
     * Number of executors suited for the platform
     */
    @Query("select count(e) from GameExecutorEntity e join e.platformIds p where p = :platformId")
    long countSuitedFor(@Param("platformId") UUID platformId);
}