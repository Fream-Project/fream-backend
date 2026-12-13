package org.fream.plugin.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository of the plugin repositories
 */
public interface PluginRepositoryRepository extends JpaRepository<PluginRepositoryEntity, UUID> {

    /**
     * Repository by URL
     * @param url: String
     * @return Optional repository
     */
    Optional<PluginRepositoryEntity> findByUrl(String url);

    /**
     * All repositories, oldest first
     * @return List of repositories
     */
    List<PluginRepositoryEntity> findAllByOrderByAddedAtAsc();
}
