package org.fream.gamemanagement.database.library;

import org.fream.gamemanagement.database.game.Game;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.FileNotFoundException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Implementation of the LibraryServicer Interface
 */
@Service
public class LibraryService implements LibraryServiceInterface {

    private final LibraryRepository libraryRepository;

    public LibraryService(LibraryRepository libraryRepository) {
        this.libraryRepository = libraryRepository;
    }

    /**
     * All libraries
     * @return List of libraries
     */
    @Override
    public List<LibraryEntity> findAll() {
        return libraryRepository.findAll();
    }

    /**
     * Library by id
     * @param id: UUID of the library
     * @return Optional library
     */
    @Override
    public Optional<LibraryEntity> findById(UUID id) {
        return libraryRepository.findById(id);
    }

    /**
     * Library exists
     * @param id: UUID of the library
     * @return true if it exists
     */
    @Override
    public boolean existsById(UUID id) {
        return libraryRepository.existsById(id);
    }

    /**
     * Creates a library for an existing folder
     * @param name: String name
     * @param folderPath: String folder of the library
     * @param defaultPlatformId: UUID platform for new games, null for none
     * @return LibraryEntity created
     * @throws FileNotFoundException folder does not exist
     */
    @Override
    @Transactional
    public LibraryEntity createLibrary(String name, String folderPath, UUID defaultPlatformId) throws FileNotFoundException {
        LibraryEntity library = new LibraryEntity(name, folderPath);
        library.setDefaultPlatformId(defaultPlatformId);
        return libraryRepository.save(library);
    }

    /**
     * Saves a library
     * @param library: Library to save
     */
    @Override
    @Transactional
    public void save(Library library) {
        libraryRepository.save(entity(library));
    }

    /**
     * Deletes a library
     * @param library: Library to delete
     */
    @Override
    @Transactional
    public void delete(Library library) {
        libraryRepository.delete(entity(library));
    }

    /**
     * Removes a game from a library
     * @param libraryId: UUID of the library
     * @param game: Game to remove
     */
    @Override
    @Transactional
    public void removeGameFromLibrary(UUID libraryId, Game game) {
        libraryRepository.findById(libraryId).ifPresent(library -> {
            // If library exists
            // Delete Game from Library
            library.deleteGameFromLibrary(game);
            // Save Changes
            libraryRepository.save(library);
        });
    }

    /**
     * The libraries of this service are its entities, from findById etc., anything else is a programming error
     */
    private static LibraryEntity entity(Library library) {
        if (library instanceof LibraryEntity entity) {
            return entity;
        }
        throw new IllegalArgumentException("Library " + library.getId() + " was not loaded by the LibraryService");
    }
}
