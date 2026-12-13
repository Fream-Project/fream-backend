package org.fream.gamemanagement;

import org.fream.gamemanagement.database.executor.GameExecutorEntity;
import org.fream.gamemanagement.database.executor.GameExecutorServiceInterface;
import org.fream.gamemanagement.database.game.Game;
import org.fream.gamemanagement.database.game.GameServiceInterface;
import org.fream.gamemanagement.database.library.Library;
import org.fream.gamemanagement.database.library.LibraryEntity;
import org.fream.gamemanagement.database.library.LibraryServiceInterface;
import org.fream.gamemanagement.database.library.ScannedFolder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * Admin operations on libraries and scanned folders
 */
@Service
@Slf4j
public class LibraryAdminService implements LibraryAdminServiceInterface {

    private final LibraryServiceInterface libraryService;
    private final GameServiceInterface gameService;
    private final GameExecutorServiceInterface gameExecutorService;

    public LibraryAdminService(LibraryServiceInterface libraryService,
                               GameServiceInterface gameService,
                               GameExecutorServiceInterface gameExecutorService) {
        this.libraryService = libraryService;
        this.gameService = gameService;
        this.gameExecutorService = gameExecutorService;
    }

    /**
     * Library with folders and games
     * @param libraryUUID: UUID of the library
     * @return Map of details, null if unknown
     */
    @Override
    @Transactional
    public Map<String, Object> getLibraryDetails(UUID libraryUUID) {
        Optional<? extends Library> libraryOpt = libraryService.findById(libraryUUID);
        if (libraryOpt.isEmpty()) {
            return null;
        }

        Library library = libraryOpt.get();
        Map<String, String> scannedFoldersGameTitle = new HashMap<>();

        for (ScannedFolder next : library.getScannedFolderNames()) {
            String gameUUID = "Ignored";

            for (UUID uuid : library.getGamesUUIDs()) {
                Optional<? extends Game> gameOpt = gameService.findById(uuid);
                if (gameOpt.isPresent() && gameOpt.get().getFolderName().equals(next.folderName())) {
                    gameUUID = gameOpt.get().getId().toString();
                    break;
                }
            }
            scannedFoldersGameTitle.put(next.folderName(), gameUUID);
        }

        return Map.of(
                "name", library.getName() != null ? library.getName() : "",
                "scannedFolders", scannedFoldersGameTitle
        );
    }

    /**
     * Removes a folder entry and its game
     * @param libraryUUID: UUID of the library
     * @param folderName: String folder
     * @param gameUUIDStr: String id of the game
     * @return true if removed
     */
    @Override
    @Transactional
    public boolean removeScannedFolder(UUID libraryUUID, String folderName, String gameUUIDStr) {
        Optional<? extends Library> libraryOpt = libraryService.findById(libraryUUID);
        if (libraryOpt.isEmpty() || !(libraryOpt.get() instanceof LibraryEntity library)) {
            return false;
        }

        Iterator<ScannedFolder> iterator = library.getScannedFolderNames().iterator();
        boolean found = false;

        while (iterator.hasNext()) {
            ScannedFolder next = iterator.next();
            if (next.folderName().equals(folderName)) {
                iterator.remove();

                Optional<UUID> gameUuidOpt;
                try {
                    gameUuidOpt = Optional.of(UUID.fromString(gameUUIDStr));
                } catch (Exception e) {
                    gameUuidOpt = Optional.empty();
                }

                if (gameUuidOpt.isPresent()) {
                    UUID gameUuid = gameUuidOpt.get();
                    library.getGamesUUIDs().remove(gameUuid);
                    gameService.deleteGame(gameUuid);
                }

                found = true;
                libraryService.save(library);
                break;
            }
        }
        return found;
    }

    /**
     * Renames a library or changes its path
     * @param libraryUUID: UUID of the library
     * @param newName: String new name
     * @param newLibraryPath: String new path
     * @return true if updated
     */
    @Override
    @Transactional
    public boolean updateLibrary(UUID libraryUUID, String newName, String newLibraryPath) {
        Optional<? extends Library> libraryOpt = libraryService.findById(libraryUUID);
        if (libraryOpt.isEmpty() || !(libraryOpt.get() instanceof LibraryEntity library)) {
            return false;
        }

        boolean libraryChanged = false;

        // Check if name has changed
        if (newName != null && !newName.isBlank() && !newName.equals(library.getName())) {
            library.setName(newName);
            libraryChanged = true;
        }

        // Check if folderPath has changed
        if (newLibraryPath != null && !newLibraryPath.isBlank() && !newLibraryPath.equals(library.getFolderPath())) {
            library.setFolderPath(newLibraryPath);

            for (UUID gameUuid : new HashSet<>(library.getGamesUUIDs())) {
                gameService.deleteGame(gameUuid);
            }

            library.getGamesUUIDs().clear();
            library.getScannedFolderNames().clear();

            libraryChanged = true;
        }

        if (libraryChanged) {
            libraryService.save(library);
            return true;
        }
        return false;
    }

    /**
     * Platform for new games of the library
     * @param libraryUUID: UUID of the library
     * @param platformId: UUID platform, null for none
     * @return false when the library does not exist
     */
    @Override
    @Transactional
    public boolean setDefaultPlatform(UUID libraryUUID, UUID platformId) {
        Optional<? extends Library> libraryOpt = libraryService.findById(libraryUUID);
        if (libraryOpt.isEmpty() || !(libraryOpt.get() instanceof LibraryEntity library)) {
            return false;
        }
        library.setDefaultPlatformId(platformId);
        libraryService.save(library);
        return true;
    }

    /**
     * Removes a library with its games
     * @param libraryUUID: UUID of the library
     * @return true if removed
     */
    @Override
    @Transactional
    public boolean removeLibrary(UUID libraryUUID) {
        Optional<? extends Library> libraryOpt = libraryService.findById(libraryUUID);
        if (libraryOpt.isEmpty() || !(libraryOpt.get() instanceof LibraryEntity library)) {
            return false;
        }

        Set<UUID> gameExecUUIDs = new HashSet<>();

        for (UUID uuid : new HashSet<>(library.getGamesUUIDs())) {
            Optional<? extends Game> gameOpt = gameService.findById(uuid);
            if (gameOpt.isPresent()) {
                gameExecUUIDs.addAll(gameOpt.get().getGameExecuterUUIDs());
                gameService.deleteGame(gameOpt.get().getId());
            }
        }

        libraryService.delete(library);

        for (UUID uuid : gameExecUUIDs) {
            gameExecutorService.findById(uuid).ifPresent(gameExecutor -> {
                if (gameExecutor instanceof GameExecutorEntity entity) {
                    gameExecutorService.refreshGameUUIDs(entity);
                }
            });
        }

        return true;
    }
}