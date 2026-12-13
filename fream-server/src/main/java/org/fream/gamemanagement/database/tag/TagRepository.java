package org.fream.gamemanagement.database.tag;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

/**
 * Repository of the admin tags
 */
public interface TagRepository extends JpaRepository<TagEntity, UUID> {

    /**
     * Tag by name, case ignored
     * @param name: String name
     * @return Optional tag
     */
    Optional<TagEntity> findByNameIgnoreCase(String name);
}
