// GameRuntimeRepository.java
package org.fream.gamemanagement.database.runtime;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA Repository for managing {@link GameRuntimeEntity} instances
 */
@Repository
public interface GameRuntimeRepository extends JpaRepository<GameRuntimeEntity, UUID> {
    /**
     * Installed runtimes
     * @return List of runtimes
     */
    List<GameRuntimeEntity> findByInstalledTrue();
    /**
     * Installed runtimes of a category
     * @param category: String category
     * @return List of runtimes
     */
    List<GameRuntimeEntity> findByCategoryAndInstalledTrue(String category);
    /**
     * Runtime by name, category and version
     * @param name: String name
     * @param category: String category
     * @param versionTag: String version tag
     * @return Optional runtime
     */
    Optional<GameRuntimeEntity> findByNameAndCategoryAndVersionTag(String name, String category, String versionTag);
}