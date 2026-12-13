package org.fream.mediamanagement;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

/**
 * Repository of MediaEntities
 */
public interface MediaRepository extends JpaRepository<MediaEntity, UUID> {

    /**
     * Media of a category
     * @param category: MediaCategory
     * @return List of media
     */
    List<MediaEntity> findByCategory(MediaCategory category);
}