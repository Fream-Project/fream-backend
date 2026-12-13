package org.fream.gamemanagement.database.runtime;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Service interface for managing server side game runtimes and file state
 */
public interface GameRuntimeServiceInterface {
    /**
     * Registers a runtime, not installed yet
     * @param name: String name of the runtime
     * @param versionTag: String version tag
     * @param category: String category like Proton
     * @return GameRuntime registered
     */
    GameRuntime registerRuntime(String name, String versionTag, String category);
    /**
     * Marks a runtime as downloaded on the server
     * @param id: UUID of the runtime
     * @param mediaUUID: UUID of the stored archive
     * @param archiveFilename: String file name of the archive
     * @param sizeBytes: long size of the archive
     * @return GameRuntime updated
     */
    GameRuntime markAsInstalled(UUID id, UUID mediaUUID, String archiveFilename, long sizeBytes);
    /**
     * Deletes a runtime
     * @param id: UUID of the runtime
     */
    void deleteRuntime(UUID id);
    /**
     * All runtimes
     * @return List of runtimes
     */
    List<? extends GameRuntime> getAllRuntimes();
    /**
     * Runtimes downloaded on the server
     * @return List of installed runtimes
     */
    List<? extends GameRuntime> getInstalledRuntimes();
    /**
     * Installed runtimes of a category
     * @param category: String category like Proton
     * @return List of installed runtimes
     */
    List<? extends GameRuntime> getInstalledRuntimesByCategory(String category);
    /**
     * Runtime by id
     * @param id: UUID of the runtime
     * @return Optional runtime
     */
    Optional<? extends GameRuntime> getRuntimeById(UUID id);
}