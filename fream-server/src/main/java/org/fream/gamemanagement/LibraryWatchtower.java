package org.fream.gamemanagement;

import org.fream.api.APIException;
import org.fream.api.ApiProviderRegistryInterface;
import org.fream.api.dto.GameResultForm;
import org.fream.api.game.AbstractGameApiProvider;
import org.fream.api.game.ProviderGame;
import org.fream.events.CoreEvents;
import org.fream.events.FreamEvents;
import org.fream.gamemanagement.database.game.Game;
import org.fream.gamemanagement.database.game.GameEntity;
import org.fream.gamemanagement.database.game.GameMetadata;
import org.fream.gamemanagement.database.game.GameServiceInterface;
import org.fream.gamemanagement.database.library.Library;
import org.fream.gamemanagement.database.library.LibraryEntity;
import org.fream.gamemanagement.database.library.LibraryServiceInterface;
import org.fream.gamemanagement.database.library.ScannedFolder;
import org.fream.settings.SettingsServiceInterface;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.fream.gamemanagement.database.library.LibraryLock;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.File;
import java.util.*;

/**
 * Scans library folders and creates or removes games
 */
@Slf4j
@Service
public class LibraryWatchtower {

    private final FreamEvents events;

    private final LibraryServiceInterface libraryService;
    private final GameServiceInterface gameService;
    private final SettingsServiceInterface settingsService;
    private final TaskProgressServiceInterface taskProgressService;
    private final GameAdminServiceInterface gameAdminService;
    private final ApiProviderRegistryInterface apiProviderRegistry;

    private boolean runningScan;
    private final LibraryLock libraryLock;
    private final TransactionTemplate transactions;

    public LibraryWatchtower(LibraryServiceInterface libraryService,
                             GameServiceInterface gameService,
                             SettingsServiceInterface settingsService,
                             TaskProgressServiceInterface taskProgressService,
                             GameAdminServiceInterface gameAdminService, ApiProviderRegistryInterface apiProviderRegistry,
                             FreamEvents events, LibraryLock libraryLock, PlatformTransactionManager transactionManager) {
        this.libraryLock = libraryLock;
        this.transactions = new TransactionTemplate(transactionManager);
        this.events = events;
        this.libraryService = libraryService;
        this.gameService = gameService;
        this.settingsService = settingsService;
        this.taskProgressService = taskProgressService;
        this.gameAdminService = gameAdminService;
        this.runningScan = false;
        this.apiProviderRegistry = apiProviderRegistry;
    }

    /**
     * Scans one library under the library lock
     * @param libraryUUID: UUID of the library
     */
    @Async
    public void scanLibrary(UUID libraryUUID) {
        libraryLock.run(() -> transactions.executeWithoutResult(_ -> scanLibraryLocked(libraryUUID)));
    }

    /**
     * Helper Method: Scans one library with progress task
     * @param libraryUUID: UUID of the library
     */
    private void scanLibraryLocked(UUID libraryUUID) {
        if (!runningScan) {
            runningScan = true;
            taskProgressService.startTask("scan-library", "Starting library scan...");
            int neededConfidence = Integer.parseInt(settingsService.getSettingValueByKeyOr("needed_confidence_level", "90"));
            Optional<? extends Library> libraryOpt = libraryService.findById(libraryUUID);
            if (libraryOpt.isPresent() && libraryOpt.get() instanceof LibraryEntity library) {
                scanLibrary(library, neededConfidence);
            } else {
                log.warn("Attempting to scan library with UUID {}, but it does not exist.", libraryUUID);
                taskProgressService.sendUpdate("scan-library", "Library not found!");
            }
            taskProgressService.finishTask("scan-library", "Scan finished!");
            runningScan = false;
        }
    }

    /**
     * Scans all libraries under the library lock
     */
    @Async
    public void scanAllLibraries() {
        libraryLock.run(() -> transactions.executeWithoutResult(_ -> scanAllLibrariesLocked()));
    }

    /**
     * Helper Method: Scans all libraries with progress task
     */
    private void scanAllLibrariesLocked() {
        if (!runningScan) {
            runningScan = true;
            List<? extends Library> allLibraries = libraryService.findAll();
            taskProgressService.startTask("scan-library", "Scanning " + allLibraries.size() + " Libraries");

            int neededConfidence = Integer.parseInt(settingsService.getSettingValueByKeyOr("needed_confidence_level", "90"));

            for (Library library : allLibraries) {
                if (library instanceof LibraryEntity libraryEntity) {
                    scanLibrary(libraryEntity, neededConfidence);
                }
            }
            taskProgressService.finishTask("scan-library", "Scan finished!");
            runningScan = false;
        }
    }

    /**
     * Scans a library, errors logged
     * @param library: Library to scan
     * @param neededConfidence: int minimum title similarity
     */
    protected void scanLibrary(Library library, int neededConfidence) {
        try {
            scan(library, neededConfidence);
        } catch (Exception e) {
            log.error("Scan for Library {} failed!", library.getName(), e);
        }
    }

    /**
     * New folders become identified games, removed folders lose their game
     * @param libraryParam: Library to scan
     * @param neededConfidenceLevel: int minimum title similarity
     * @throws APIException provider failed
     */
    protected void scan(Library libraryParam, int neededConfidenceLevel) throws APIException {
        if (!(libraryParam instanceof LibraryEntity library)) {
            return;
        }

        log.info("Scan started for Library {}!", library.getName());
        taskProgressService.sendUpdate("scan-library", "Scan started for Library " + library.getName());
        File folder = new File(library.getFolderPath());
        File[] files = folder.listFiles();

        if (files == null) {
            log.warn("Folder path {} for library {} does not exist or is not readable.", library.getFolderPath(), library.getName());
            return;
        }

        List<File> currentFoldersOnDisk = new ArrayList<>();
        for (File fileEntry : files) {
            // Hidden folders are skipped: an import copies a game into ".fream-import-" before renaming it
            if (fileEntry.isDirectory() && !fileEntry.getName().startsWith(".")) {
                currentFoldersOnDisk.add(fileEntry);
            }
        }

        if (!library.getGamesUUIDs().isEmpty()) {
            List<Game> gamesToDelete = new ArrayList<>();

            for (UUID gameUuid : new HashSet<>(library.getGamesUUIDs())) {
                Optional<? extends Game> gameOpt = gameService.findById(gameUuid);
                if (gameOpt.isPresent()) {
                    Game game = gameOpt.get();
                    boolean stillExist = false;
                    for (File f : currentFoldersOnDisk) {
                        if (game.getFolderName() != null && game.getFolderName().equals(f.getName())) {
                            stillExist = true;
                            break;
                        }
                    }
                    if (!stillExist) {
                        gamesToDelete.add(game);
                    }
                }
            }

            for (Game gameToDelete : gamesToDelete) {
                library.deleteGameFromLibrary(gameToDelete);
                gameService.deleteGame(gameToDelete.getId());
            }
        }

        Iterator<File> folderIterator = currentFoldersOnDisk.iterator();

        while (folderIterator.hasNext()) {
            File folderOnDisk = folderIterator.next();
            String folderName = folderOnDisk.getName();

            boolean isAlreadyScanned = library.getScannedFolderNames().stream()
                    .anyMatch(f -> f.folderName().equals(folderName));

            if (!isAlreadyScanned && !library.getGamesUUIDs().isEmpty()) {
                for (UUID gameUuid : library.getGamesUUIDs()) {
                    Optional<? extends Game> gameOpt = gameService.findById(gameUuid);
                    if (gameOpt.isPresent() && folderName.equals(gameOpt.get().getFolderName())) {
                        isAlreadyScanned = true;
                        break;
                    }
                }
            }
            if (isAlreadyScanned) {
                folderIterator.remove();
            }
        }

        int currentfolder = 0;
        int folderCount = currentFoldersOnDisk.size();

        AbstractGameApiProvider gameProvider = apiProviderRegistry.getMainGameApiProvider().orElse(null);

        if (gameProvider == null) {
            log.error("No active main Game API Provider available for library scan!");
            taskProgressService.sendUpdate("scan-library", "Scan failed: No active Game API Provider!");
            return;
        }

        for (File f : currentFoldersOnDisk) {
            String folderName = f.getName();

            currentfolder++;
            taskProgressService.sendUpdate("scan-library", "Scanning " + folderName + " - " + currentfolder + "/" + folderCount);

            List<GameResultForm> foundGames = new ArrayList<>(gameProvider.findGames(folderName, 25));
            foundGames.removeIf(foundGame -> foundGame.confidence() < neededConfidenceLevel);

            String uuid;
            if (!foundGames.isEmpty()) {
                foundGames.sort(Comparator.comparingInt(GameResultForm::confidence).reversed());
                GameResultForm bestMatch = foundGames.getFirst();
                ProviderGame bestMatchGame = gameProvider.getGameDetailsById(String.valueOf(bestMatch.id()));

                GameMetadata metadata = gameAdminService.fetchMetadataAndDownloadMedia(bestMatchGame);

                GameEntity game = GameEntity.create(library, folderName, metadata);
                game.setPlatformId(library.getDefaultPlatformId());
                gameService.save(game);
                library.getGamesUUIDs().add(game.getId());
                uuid = game.getId().toString();
            } else {
                GameEntity game = new GameEntity();
                game.setFolderName(folderName);
                game.setTitle(folderName);
                game.setLibrary(library);
                game.setIdentified(false);
                game.setPlatformId(library.getDefaultPlatformId());
                gameService.save(game);
                library.getGamesUUIDs().add(game.getId());
                uuid = game.getId().toString();
            }

            ScannedFolder newRecord = new ScannedFolder(uuid, folderName);
            library.getScannedFolderNames().add(newRecord);
        }

        libraryService.save(library);
        taskProgressService.sendUpdate("scan-library", library.getName() + " scanned!");
        events.publish(new CoreEvents.LibraryScanned(library.getId()));
    }
}