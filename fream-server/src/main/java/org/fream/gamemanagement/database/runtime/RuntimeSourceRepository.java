package org.fream.gamemanagement.database.runtime;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

/**
 * Spring Data JPA Repository for managing {@link RuntimeSourceEntity} instances
 */
@Repository
public interface RuntimeSourceRepository extends JpaRepository<RuntimeSourceEntity, UUID> {

    /**
     * Finds all runtime sources that are currently enabled
     * @return List of active RuntimeSourceEntity instances
     */
    List<RuntimeSourceEntity> findByEnabledTrue();

    /**
     * Finds all runtime sources belonging to a specific category
     * @param category Category name, e.g. "Proton", "Luxtorpeda"
     * @return List of matching RuntimeSourceEntity instances
     */
    List<RuntimeSourceEntity> findByCategory(String category);
}