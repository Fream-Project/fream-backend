package org.fream.gamemanagement;

import org.fream.api.ApiProviderRegistryInterface;
import org.fream.api.game.AbstractGameApiProvider;
import org.fream.api.game.GameProviderIdentifier;
import org.fream.api.game.ProviderGame;
import org.fream.gamemanagement.database.executor.GameExecutor;
import org.fream.gamemanagement.database.executor.GameExecutorServiceInterface;
import org.fream.gamemanagement.database.game.Game;
import org.fream.gamemanagement.database.game.GameEntity;
import org.fream.gamemanagement.database.game.GameMetadata;
import org.fream.gamemanagement.database.game.GameServiceInterface;
import org.fream.gamemanagement.database.library.LibraryEntity;
import org.fream.gamemanagement.database.library.LibraryLock;
import org.fream.gamemanagement.database.library.LibraryServiceInterface;
import org.fream.gamemanagement.database.library.ScannedFolder;
import org.fream.gamemanagement.database.platform.PlatformServiceInterface;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Comparator;
import java.util.HashSet;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * {@link GameImportInterface}: checks everything, then moves the package and creates the game under the library lock
 */
@Slf4j
@Service
public class GameImportService implements GameImportInterface {

    static final String MANIFEST = "manifest.sha256";
    static final String HIDDEN_PREFIX = ".fream-import-";

    private final LibraryServiceInterface libraries;
    private final GameServiceInterface games;
    private final GameExecutorServiceInterface executors;
    private final PlatformServiceInterface platforms;
    private final ApiProviderRegistryInterface providers;
    private final GameAdminServiceInterface gameAdmin;
    private final GamePackerInterface packer;
    private final LibraryLock libraryLock;
    private final TransactionTemplate transactions;
    /**
     * Tests turn this off to take the way over another file system, copy, then rename
     */
    boolean renameFirst = true;

    public GameImportService(LibraryServiceInterface libraries, GameServiceInterface games,
                             GameExecutorServiceInterface executors, PlatformServiceInterface platforms,
                             ApiProviderRegistryInterface providers, GameAdminServiceInterface gameAdmin,
                             GamePackerInterface packer, LibraryLock libraryLock,
                             PlatformTransactionManager transactionManager) {
        this.libraries = libraries;
        this.games = games;
        this.executors = executors;
        this.platforms = platforms;
        this.providers = providers;
        this.gameAdmin = gameAdmin;
        this.packer = packer;
        this.libraryLock = libraryLock;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    /**
     * Imports a package into a library and creates its game
     * @param request: ImportRequest what to import
     * @return Game created
     */
    @Override
    public Game importPackage(ImportRequest request) throws IOException, InterruptedException {
        if (request == null) throw new IllegalArgumentException("No import request");
        Path source = request.packageDir();
        if (source == null || !Files.isRegularFile(source.resolve(MANIFEST))) {
            throw new IllegalArgumentException("No package (folder with " + MANIFEST + "): " + source);
        }
        String folder = checkedFolderName(request.folderName());
        LibraryEntity library = library(request.libraryId());
        Path libraryDir = Path.of(library.getFolderPath());
        if (!Files.isDirectory(libraryDir)) throw new IllegalArgumentException("Library folder missing: " + libraryDir);
        if (request.platformId() != null && platforms.findById(request.platformId()).isEmpty()) {
            throw new IllegalArgumentException("Unknown platform " + request.platformId());
        }
        for (UUID executor : request.executorIds()) {
            if (executor == null || executors.findById(executor).isEmpty()) {
                throw new IllegalArgumentException("Unknown executor " + executor);
            }
        }
        if (request.externalId() == null || request.externalId().isBlank()) {
            throw new IllegalArgumentException("No id of the game at the provider");
        }
        if (request.verify()) packer.verify(source, null);

        // The metadata, and its pictures before anything moves: an unknown provider game stops the import
        AbstractGameApiProvider provider = provider(request.providerName());
        ProviderGame details;
        try {
            details = provider.getGameDetailsById(request.externalId().trim());
        } catch (Exception e) {
            throw new IllegalArgumentException("Game " + request.externalId() + " not found at " + provider.getProviderName() + ": " + e.getMessage());
        }
        if (details == null) {
            throw new IllegalArgumentException("Game " + request.externalId() + " not found at " + provider.getProviderName());
        }
        GameMetadata metadata = gameAdmin.fetchMetadataAndDownloadMedia(details);
        GameProviderIdentifier identifier = new GameProviderIdentifier(provider.getProviderName(), request.externalId().trim());

        Path target = libraryDir.resolve(folder);
        Moved moved = new Moved();
        try {
            Game game = libraryLock.call(() -> transactions.execute(_ -> {
                LibraryEntity lib = library(request.libraryId());
                boolean known = lib.getScannedFolderNames().stream().anyMatch(f -> f.folderName().equals(folder))
                        || lib.getGamesUUIDs().stream().map(games::findById)
                        .anyMatch(g -> g.isPresent() && folder.equals(g.get().getFolderName()));
                if (known || Files.exists(target)) {
                    throw new IllegalArgumentException("The library already has a folder " + folder);
                }
                try {
                    move(source, libraryDir, target, moved, renameFirst);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
                GameEntity entity = GameEntity.create(lib, folder, metadata);
                HashSet<GameProviderIdentifier> ids = entity.getProviderIdentifiers() == null
                        ? new HashSet<>() : new HashSet<>(entity.getProviderIdentifiers());
                ids.add(identifier);
                entity.setProviderIdentifiers(ids);
                entity.setIdentified(true);
                entity.setPlatformId(request.platformId() != null ? request.platformId() : lib.getDefaultPlatformId());
                if (request.execPath() != null && !request.execPath().isBlank()) entity.setExecPath(request.execPath().trim());
                entity.getGameExecuterUUIDs().addAll(request.executorIds());
                games.save(entity);
                for (UUID executorId : request.executorIds()) {
                    GameExecutor executor = executors.findById(executorId).orElseThrow();
                    executor.getGamesUUIDs().add(entity.getId());
                    executors.save(executor);
                }
                lib.getGamesUUIDs().add(entity.getId());
                lib.getScannedFolderNames().add(new ScannedFolder(entity.getId().toString(), folder));
                libraries.save(lib);
                return entity;
            }));
            if (moved.copied) deleteTree(source);
            log.info("Imported {} as game {} into library {}", folder, game.getId(), library.getName());
            // Loaded completely, so callers can read it outside of a transaction
            return games.findById(game.getId()).map(Game.class::cast).orElse(game);
        } catch (RuntimeException e) {
            undo(source, target, moved);
            if (e instanceof UncheckedIOException io) throw io.getCause();
            throw e;
        }
    }

    /**
     * State of a move for undo
     */
    private static final class Moved {
        boolean renamed;
        boolean copied;
    }

    /**
     * Helper Method: Renames the package into the library or copies it through a hidden folder
     * @param source: Path package folder
     * @param libraryDir: Path library folder
     * @param target: Path game folder
     * @param moved: Moved state for undo
     * @param renameFirst: boolean try rename before copy
     */
    private static void move(Path source, Path libraryDir, Path target, Moved moved, boolean renameFirst) throws IOException {
        if (renameFirst) {
            try {
                Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
                moved.renamed = true;
                return;
            } catch (AtomicMoveNotSupportedException e) {
                // another file system: copy first
            }
        }
        Path hidden = libraryDir.resolve(HIDDEN_PREFIX + UUID.randomUUID());
        try {
            copyTree(source, hidden);
            Files.move(hidden, target, StandardCopyOption.ATOMIC_MOVE);
            moved.copied = true;
        } catch (IOException | RuntimeException e) {
            deleteTree(hidden);
            throw e;
        }
    }

    /**
     * Helper Method: Puts a moved package back
     * @param source: Path package folder
     * @param target: Path game folder
     * @param moved: Moved state
     */
    private static void undo(Path source, Path target, Moved moved) {
        try {
            if (moved.renamed) {
                Files.move(target, source, StandardCopyOption.ATOMIC_MOVE);
            } else if (moved.copied) {
                deleteTree(target);
            }
        } catch (IOException e) {
            log.error("Import failed and the package could not be moved back from {} to {}", target, source, e);
        }
    }

    /**
     * Helper Method: Copies a folder tree
     * @param from: Path source
     * @param to: Path target
     */
    private static void copyTree(Path from, Path to) throws IOException {
        Files.walkFileTree(from, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                Files.createDirectories(to.resolve(from.relativize(dir)));
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.copy(file, to.resolve(from.relativize(file)), StandardCopyOption.COPY_ATTRIBUTES);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    /**
     * Helper Method: Deletes a folder tree, errors logged
     * @param dir: Path to delete
     */
    private static void deleteTree(Path dir) {
        if (!Files.exists(dir)) return;
        try (Stream<Path> paths = Files.walk(dir)) {
            paths.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException e) {
                    log.warn("Could not delete {}", p, e);
                }
            });
        } catch (IOException e) {
            log.warn("Could not delete {}", dir, e);
        }
    }

    /**
     * Helper Method: Folder name without path, not hidden, within MAX_FOLDER_NAME
     * @param name: String folder name
     * @return String trimmed name
     * @throws IllegalArgumentException invalid name
     */
    static String checkedFolderName(String name) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty() || n.length() > MAX_FOLDER_NAME || n.startsWith(".") || n.contains("/") || n.contains("\\")
                || n.chars().anyMatch(c -> c < 32 || c == 127)) {
            throw new IllegalArgumentException("Invalid folder name: " + name);
        }
        return n;
    }

    /**
     * Takes a game out of its library under the library lock
     * @param gameId: UUID of the game
     * @param deleteFiles: boolean delete its folder too
     * @return false when there is no such game
     */
    @Override
    public boolean removeGame(UUID gameId, boolean deleteFiles) throws IOException {
        if (gameId == null) return false;
        Path folder = libraryLock.call(() -> transactions.execute(_ -> {
            Game game = games.findById(gameId).orElse(null);
            if (game == null) return null;
            LibraryEntity lib = libraries.findAll().stream().filter(LibraryEntity.class::isInstance)
                    .map(LibraryEntity.class::cast).filter(l -> l.getGamesUUIDs().contains(gameId)).findFirst().orElse(null);
            Path dir = null;
            if (lib != null) {
                lib.deleteGameFromLibrary(game);
                libraries.save(lib);
                if (game.getFolderName() != null && !game.getFolderName().isBlank()) {
                    Path root = Path.of(lib.getFolderPath()).toAbsolutePath().normalize();
                    Path candidate = root.resolve(game.getFolderName()).normalize();
                    if (candidate.startsWith(root) && !candidate.equals(root)) dir = candidate;
                }
            }
            games.deleteGame(gameId);
            return dir == null ? Path.of("") : dir;
        }));
        if (folder == null) return false;
        if (deleteFiles && !folder.toString().isEmpty() && Files.isDirectory(folder, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            deleteTree(folder);
            if (Files.exists(folder)) throw new IOException("The folder " + folder + " could not be deleted completely");
            log.info("Removed game {} with its folder {}", gameId, folder);
        }
        return true;
    }

    /**
     * Helper Method: Library by id
     * @param id: UUID of the library
     * @return LibraryEntity
     * @throws IllegalArgumentException unknown library
     */
    private LibraryEntity library(UUID id) {
        if (id == null) throw new IllegalArgumentException("No library");
        return libraries.findById(id).filter(LibraryEntity.class::isInstance).map(LibraryEntity.class::cast)
                .orElseThrow(() -> new IllegalArgumentException("Unknown library " + id));
    }

    /**
     * Helper Method: Game provider by name, main one if empty
     * @param name: String provider
     * @return AbstractGameApiProvider
     * @throws IllegalArgumentException none active or unknown
     */
    private AbstractGameApiProvider provider(String name) {
        if (name == null || name.isBlank()) {
            return providers.getMainGameApiProvider()
                    .orElseThrow(() -> new IllegalArgumentException("No main game provider is active"));
        }
        return providers.getProvider(name.trim())
                .orElseThrow(() -> new IllegalArgumentException("Unknown provider " + name));
    }
}
