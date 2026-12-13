package org.fream.gamemanagement.database.library;

import java.util.Set;
import java.util.UUID;

/**
 * Interface of Game Library
 */
public interface Library {
    /**
     * Get UUID of the Library
     * @return Library UUID
     */
    UUID getId();

    /**
     * Get Name of the Library
     * @return Name as String
     */
    String getName();

    /**
     * Get Path of the Library Folder
     * @return Path as String
     */
    String getFolderPath();

    /**
     * Get all UUIDs of a Library
     * @return all UUIDs of a Library as a Set
     */
    Set<UUID> getGamesUUIDs();

    /**
     * Get all scanned Folders of a Library
     * @return Set of ScannedFolder Records
     */
    Set<ScannedFolder> getScannedFolderNames();

    /**
     * Platform the scan gives the new games of this library
     * @return id of the platform, null when none
     */
    UUID getDefaultPlatformId();
}