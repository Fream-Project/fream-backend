package org.fream.gamemanagement.database.library;

import org.fream.gamemanagement.database.game.Game;

import java.io.FileNotFoundException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Interface for Library Service
 */
public interface LibraryServiceInterface {
    /**
     * Find all Libraries
     * @return List of Libraries
     */
    List<? extends Library> findAll();

    /**
     * Find Library by UUID
     * @param id: UUID UUID of the targeted Library
     * @return Optional Library Object, empty -> no Library Found
     */
    Optional<? extends Library> findById(UUID id);

    /**
     * Exists Library by UUID
     * @param id: UUID UUID of the targeted Library
     * @return Boolean, true if Library exists
     */
    boolean existsById(UUID id);

    /**
     * Create Library
     * @param name: String Name as String of the Library to be created
     * @param folderPath: String Path to the Library Folder as String
     * @param defaultPlatformId: UUID platform the scan gives new games of the library, null for none
     * @return the created Library
     * @throws FileNotFoundException if Folder dont exists
     */
    Library createLibrary(String name, String folderPath, UUID defaultPlatformId) throws FileNotFoundException;

    /**
     * Save Library Entity
     * @param library: Library Library Entity Object to be saved
     */
    void save(Library library);

    /**
     * Delete Library from DB
     * @param library: Library Library Object to be deleted
     */
    void delete(Library library);

    /**
     * removed specified Game Object from Library
     * @param libraryId: UUID targeted Library UUID
     * @param game: Game targeted Game to be removed from the Library
     */
    void removeGameFromLibrary(UUID libraryId, Game game);
}