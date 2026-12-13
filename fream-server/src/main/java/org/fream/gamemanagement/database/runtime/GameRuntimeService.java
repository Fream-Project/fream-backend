// GameRuntimeService.java
package org.fream.gamemanagement.database.runtime;

import org.fream.mediamanagement.MediaServiceInterface;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Service implementation for managing {@link GameRuntimeEntity} persistent state and queries
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class GameRuntimeService implements GameRuntimeServiceInterface {
    private final GameRuntimeRepository repository;
    private final MediaServiceInterface mediaService;

    /**
     * Registers a runtime or returns the existing one
     * @param name: String name
     * @param versionTag: String version tag
     * @param category: String category
     * @return GameRuntimeEntity
     */
    @Override
    public GameRuntimeEntity registerRuntime(String name, String versionTag, String category) {
        log.info("[GameRuntimeService] Registering new runtime '{}' ({}) in category '{}'", name, versionTag, category);
        return repository.findByNameAndCategoryAndVersionTag(name, category, versionTag)
                .orElseGet(() -> repository.save(new GameRuntimeEntity(name, versionTag, category)));
    }

    /**
     * Marks a runtime as downloaded
     * @param id: UUID of the runtime
     * @param mediaUUID: UUID of the archive media
     * @param archiveFilename: String file name
     * @param sizeBytes: long size
     * @return GameRuntimeEntity updated
     */
    @Override
    public GameRuntimeEntity markAsInstalled(UUID id, UUID mediaUUID, String archiveFilename, long sizeBytes) {
        log.info("[GameRuntimeService] Marking runtime ID '{}' as installed with media UUID '{}'", id, mediaUUID);
        GameRuntimeEntity entity = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Game runtime not found for ID: " + id));
        entity.setInstalled(true);
        entity.setMediaUUID(mediaUUID);
        entity.setArchiveFilename(archiveFilename);
        entity.setSizeBytes(sizeBytes);
        return repository.save(entity);
    }

    /**
     * Deletes a runtime with its archive
     * @param id: UUID of the runtime
     */
    @Override
    public void deleteRuntime(UUID id) {
        log.info("[GameRuntimeService] Deleting game runtime ID '{}'", id);
        GameRuntimeEntity entity = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Game runtime not found for ID: " + id));
        if (entity.getMediaUUID() != null) {
            mediaService.deleteMedia(entity.getMediaUUID());
        }
        repository.deleteById(id);
    }

    @Override
    public List<GameRuntimeEntity> getAllRuntimes() {
        return repository.findAll();
    }

    @Override
    public List<GameRuntimeEntity> getInstalledRuntimes() {
        return repository.findByInstalledTrue();
    }

    /**
     * Installed runtimes of a category
     * @param category: String category
     * @return List of runtimes
     */
    @Override
    public List<GameRuntimeEntity> getInstalledRuntimesByCategory(String category) {
        return repository.findByCategoryAndInstalledTrue(category);
    }

    /**
     * Runtime by id
     * @param id: UUID of the runtime
     * @return Optional runtime
     */
    @Override
    public Optional<GameRuntimeEntity> getRuntimeById(UUID id) {
        return repository.findById(id);
    }
}