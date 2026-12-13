package org.fream.gamemanagement.database.library;

import org.jspecify.annotations.NonNull;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/**
 * Repository of LibraryEntities
 */
public interface LibraryRepository extends JpaRepository<LibraryEntity, UUID> {

    /**
     * Library exists
     * @param id: UUID of the library
     * @return true if it exists
     */
    boolean existsById(@NonNull UUID id);

    /**
     * Libraries with a platform as default
     * @param platformId: UUID platform
     * @return long count
     */
    long countByDefaultPlatformId(UUID platformId);
}
