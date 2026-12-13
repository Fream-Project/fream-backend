package org.fream.features.savegamesynchro;

import java.io.IOException;
import java.util.UUID;

/**
 * Upload of a save archive from the client's multipart request
 * Server-internal part of {@link SaveGameServiceInterface}, not in the plugin API
 */
public interface SaveGameServiceInternal extends SaveGameServiceInterface {

    /**
     * Stores an uploaded version and removes the oldest ones beyond the configured count of the archive
     *
     * @throws KindMismatchException if the archive holds the other kind, folder / file
     */
    SaveGame createSaveGame(UUID userUUID, CreateSaveGameDto dto) throws IOException;
}
