package org.fream.features.savegamesynchro;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Versions of the users' cloud save archives
 */
public interface SaveGameServiceInterface {

    /**
     * Version by id
     * @param saveGameUUID: UUID of the version
     * @return Optional version
     */
    Optional<SaveGame> findById(UUID saveGameUUID);

    /**
     * All versions of all archives of a user
     * @param userUUID: UUID of the user
     * @return List of versions
     */
    List<SaveGame> findAllOfUser(UUID userUUID);

    /**
     * All versions of one archive
     * @param userUUID: UUID of the user
     * @param slot: SaveSlot of the archive
     * @return List of versions, newest first
     */
    List<SaveGame> findSlot(UUID userUUID, SaveSlot slot);

    /**
     * Makes an older version the newest again
     * Copy with the current time so every client downloads it on its next sync
     * @param version: SaveGame to restore
     * @param deviceId: String device that restores
     * @return SaveGame new copy
     */
    SaveGame restore(SaveGame version, String deviceId) throws IOException;

    /**
     * Deletes one version
     * @param saveGame: SaveGame to delete
     */
    void deleteSaveGame(SaveGame saveGame);

    /**
     * Deletes all versions of an archive
     * @param userUUID: UUID of the user
     * @param slot: SaveSlot of the archive
     * @return int number of deleted versions
     */
    int deleteSlot(UUID userUUID, SaveSlot slot);

    /**
     * Deletes all per device archives of a device
     * @param userUUID: UUID of the user
     * @param deviceId: String device
     * @return int number of deleted versions
     */
    int deleteDeviceArchives(UUID userUUID, String deviceId);

    /**
     * Removes the oldest versions beyond the setting savegame_count, 0 keeps all
     * @param userUUID: UUID of the user
     * @param slot: SaveSlot of the archive
     */
    void cleanupExcessSaveGames(UUID userUUID, SaveSlot slot);

    /**
     * Archive file of a version on the server disk
     * @param saveGame: SaveGame version
     * @return Path of the zip file
     * @throws IllegalArgumentException version has no archive or its media is gone
     */
    Path getSaveArchivePath(SaveGame saveGame);

    /**
     * Archive holds the other kind, folder or file, than the upload
     */
    class KindMismatchException extends RuntimeException {
        public KindMismatchException(String message) {
            super(message);
        }
    }
}
