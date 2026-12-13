package org.fream.gamemanagement.database.genre;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

/**
 * Repository of Genre Entities
 */
public interface GenreRepository extends JpaRepository<GenreEntity, UUID> {
    /**
     * Find GenreEntity by Name String
     * @param name Name as String of the searched Genre
     * @return Optional GenreEntity, empty -> No Genre found
     */
    Optional<GenreEntity> findByName(String name);
}