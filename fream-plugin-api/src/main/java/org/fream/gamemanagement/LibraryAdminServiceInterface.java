package org.fream.gamemanagement;

import java.util.Map;
import java.util.UUID;

/**
 * Public operations of LibraryAdminService for controllers, services and plugins
 */
public interface LibraryAdminServiceInterface {

    /**
     * Library with its scanned folders and games
     * @param libraryUUID: UUID of the library
     * @return Map of library data
     */
    Map<String, Object> getLibraryDetails(UUID libraryUUID);

    /**
     * Removes a scanned folder entry and its game
     * @param libraryUUID: UUID of the library
     * @param folderName: String name of the folder
     * @param gameUUIDStr: String id of the game in the folder
     * @return true if removed
     */
    boolean removeScannedFolder(UUID libraryUUID, String folderName, String gameUUIDStr);

    /**
     * Renames a library or changes its path
     * @param libraryUUID: UUID of the library
     * @param newName: String new name
     * @param newLibraryPath: String new path
     * @return true if updated
     */
    boolean updateLibrary(UUID libraryUUID, String newName, String newLibraryPath);

    /**
     * Platform the scan gives new games of the library, existing games keep theirs
     * @param libraryUUID: UUID of the library
     * @param platformId: UUID platform, null for none
     * @return false when the library does not exist
     */
    boolean setDefaultPlatform(UUID libraryUUID, UUID platformId);

    /**
     * Removes a library with its games
     * @param libraryUUID: UUID of the library
     * @return true if removed
     */
    boolean removeLibrary(UUID libraryUUID);
}
