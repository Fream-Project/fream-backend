package org.fream.plugin.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * Repository of where installed plugins came from
 */
public interface PluginOriginRepository extends JpaRepository<PluginOriginEntity, String> {

    /**
     * Plugins from a repository
     * @param repositoryUrl: String URL
     * @return List of origins
     */
    List<PluginOriginEntity> findByRepositoryUrl(String repositoryUrl);
}
