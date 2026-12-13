package org.fream.gamemanagement;

import org.fream.api.ApiProviderRegistryInterface;
import org.fream.api.APIException;
import org.fream.api.game.AbstractGameApiProvider;
import org.fream.api.game.GameProviderIdentifier;
import org.fream.api.game.ProviderGame;
import org.fream.events.CoreEvents;
import org.fream.gamemanagement.GameImportInterface.ImportRequest;
import org.fream.gamemanagement.GamePackerInterface.PackerException;
import org.fream.gamemanagement.database.executor.GameExecutor;
import org.fream.gamemanagement.database.executor.GameExecutorServiceInterface;
import org.fream.gamemanagement.database.executor.operators.NativeOperator;
import org.fream.gamemanagement.database.game.Game;
import org.fream.gamemanagement.database.game.GameServiceInterface;
import org.fream.gamemanagement.database.library.Library;
import org.fream.gamemanagement.database.library.LibraryServiceInterface;
import org.fream.gamemanagement.database.platform.Platform;
import org.fream.gamemanagement.database.platform.PlatformServiceInterface;
import org.fream.gamemanagement.database.runtime.execution.ExecutionPlanForm;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * A packed game goes into a library and becomes a game with provider id, platform, start file and executors
 */
@SpringBootTest
@ActiveProfiles("test")
@RecordApplicationEvents
class GameImportTest {

    @Autowired private GameImportService imports;
    @Autowired private GamePackerInterface packer;
    @Autowired private LibraryServiceInterface libraries;
    @Autowired private GameServiceInterface games;
    @Autowired private GameExecutorServiceInterface executors;
    @Autowired private PlatformServiceInterface platforms;
    @Autowired private ApplicationEvents events;
    @Autowired private PlatformTransactionManager transactionManager;
    @MockitoBean private ApiProviderRegistryInterface providers;

    @TempDir Path dir;
    Path libraryDir;
    Library library;
    Platform console;
    GameExecutor emulator;

    /**
     * Setup before each test
     */
    @BeforeEach
    void setUp() throws Exception {
        AbstractGameApiProvider provider = mock(AbstractGameApiProvider.class);
        when(provider.getProviderName()).thenReturn("TEST");
        when(provider.getGameDetailsById("100")).thenReturn(new Details("100", "Space Game"));
        when(provider.getGameDetailsById("404")).thenThrow(new APIException("TEST", "not found"));
        when(providers.getProvider(anyString())).thenReturn(Optional.empty());
        when(providers.getProvider("TEST")).thenReturn(Optional.of(provider));
        when(providers.getMainGameApiProvider()).thenReturn(Optional.of(provider));

        libraryDir = Files.createDirectories(dir.resolve("library"));
        console = platforms.create("Console " + UUID.randomUUID().toString().substring(0, 6));
        library = libraries.createLibrary("Import " + UUID.randomUUID(), libraryDir.toString(), console.getId());
        emulator = executors.createExecutor("Emulator", new NativeOperator(),
                new ExecutionPlanForm(Map.of(), List.of(), true, null, null, null));
    }

    /**
     * Cleanup after each test
     */
    @AfterEach
    void renameAgain() {
        imports.renameFirst = true;
    }

    /**
     * Provider game for the test provider
     * @param providerGameId: String id at the provider
     * @param title: String title
     */
    record Details(String providerGameId, String title) implements ProviderGame {
        public String providerName() { return "TEST"; }
        public String description() { return "A test game"; }
        public int releaseYear() { return 2020; }
        public Optional<Double> rating() { return Optional.empty(); }
        public Optional<String> coverId() { return Optional.empty(); }
        public List<String> artworkIds() { return List.of(); }
        public List<String> logoIds() { return List.of(); }
        public List<String> screenshotIds() { return List.of(); }
        public List<String> trailerIds() { return List.of(); }
        public Set<String> genreNames() { return Set.of(); }
    }

    /**
     * Helper Method: Packed test game with fream-packer.sh
     * @param name: String game folder name
     * @return Path package folder
     */
    private Path packed(String name) throws Exception {
        Path src = dir.resolve("src-" + name);
        Files.createDirectories(src.resolve("bin"));
        Files.writeString(src.resolve("bin/game.x86_64"), "start");
        Path out = dir.resolve("staging/" + name);
        packer.pack(src, out, null, null, null);
        return out;
    }

    /**
     * Helper Method: Import request into the test library
     * @param pkg: Path package folder
     * @param folder: String target folder
     * @param externalId: String provider id
     * @return ImportRequest request
     */
    private ImportRequest request(Path pkg, String folder, String externalId) {
        return new ImportRequest(pkg, library.getId(), folder, "TEST", externalId, "bin/game.x86_64", null,
                List.of(emulator.getId()), true);
    }

    /**
     * A game is removed with or without its folder
     */
    @Test
    void aGameIsRemovedWithOrWithoutItsFolder() throws Exception {
        Game kept = imports.importPackage(request(packed("keep"), "Kept Files", "100"));
        assertTrue(imports.removeGame(kept.getId(), false));
        assertTrue(games.findById(kept.getId()).isEmpty());
        assertTrue(Files.isDirectory(libraryDir.resolve("Kept Files")), "the files stay");
        assertTrue(events.stream(CoreEvents.GameRemoved.class).anyMatch(e -> e.gameId().equals(kept.getId())));

        Game gone = imports.importPackage(request(packed("gone"), "Gone Files", "100"));
        assertTrue(imports.removeGame(gone.getId(), true));
        assertFalse(Files.exists(libraryDir.resolve("Gone Files")), "folder deleted");
        new TransactionTemplate(transactionManager).executeWithoutResult(_ -> {
            Library lib = libraries.findById(library.getId()).orElseThrow();
            assertFalse(lib.getGamesUUIDs().contains(gone.getId()));
            assertTrue(lib.getScannedFolderNames().stream().noneMatch(f -> f.folderName().equals("Gone Files")),
                    "a new import may use the name again");
        });
        assertFalse(imports.removeGame(UUID.randomUUID(), true), "unknown game");
        assertTrue(Files.isDirectory(libraryDir), "never the library itself");
    }

    /**
     * The package becomes a game of the library
     */
    @Test
    void thePackageBecomesAGameOfTheLibrary() throws Exception {
        Path pkg = packed("a");
        Game game = imports.importPackage(request(pkg, "Space Game", "100"));

        assertFalse(Files.exists(pkg), "moved, not copied");
        assertTrue(Files.isRegularFile(libraryDir.resolve("Space Game/manifest.sha256")));
        Game stored = games.findById(game.getId()).orElseThrow();
        assertEquals("Space Game", stored.getTitle());
        assertTrue(stored.getProviderIdentifiers().contains(new GameProviderIdentifier("TEST", "100")));
        assertEquals(console.getId(), stored.getPlatformId(), "the default of the library");
        assertEquals("bin/game.x86_64", stored.getExecPath());
        assertEquals(Set.of(emulator.getId()), stored.getGameExecuterUUIDs());
        new TransactionTemplate(transactionManager).executeWithoutResult(_ -> {
            assertTrue(executors.findById(emulator.getId()).orElseThrow().getGamesUUIDs().contains(game.getId()));
            Library lib = libraries.findById(library.getId()).orElseThrow();
            assertTrue(lib.getGamesUUIDs().contains(game.getId()));
            assertTrue(lib.getScannedFolderNames().stream().anyMatch(f -> f.folderName().equals("Space Game")),
                    "a later scan leaves the folder alone");
        });
        assertTrue(events.stream(CoreEvents.GameAdded.class).anyMatch(e -> e.gameId().equals(game.getId())));
    }

    /**
     * Another file system copies into a hidden folder first
     */
    @Test
    void anotherFileSystemCopiesIntoAHiddenFolderFirst() throws Exception {
        imports.renameFirst = false;
        Path pkg = packed("b");
        Game game = imports.importPackage(request(pkg, "Copied Game", "100"));
        assertFalse(Files.exists(pkg), "the original goes after the import");
        assertTrue(Files.isRegularFile(libraryDir.resolve("Copied Game/manifest.sha256")));
        try (var list = Files.list(libraryDir)) {
            assertTrue(list.noneMatch(p -> p.getFileName().toString().startsWith(".")), "no hidden folder left");
        }
        assertNotNull(games.findById(game.getId()).orElse(null));
    }

    /**
     * Nothing moves when the request is wrong
     */
    @Test
    void nothingMovesWhenTheRequestIsWrong() throws Exception {
        Path pkg = packed("c");
        imports.importPackage(request(packed("first"), "Taken", "100"));

        assertThrows(IllegalArgumentException.class, () -> imports.importPackage(request(pkg, "Taken", "100")));
        assertThrows(IllegalArgumentException.class, () -> imports.importPackage(request(pkg, "Unknown", "404")));
        for (String bad : List.of("../escape", ".hidden", "a/b", " ")) {
            assertThrows(IllegalArgumentException.class, () -> imports.importPackage(request(pkg, bad, "100")), bad);
        }
        assertThrows(IllegalArgumentException.class, () -> imports.importPackage(new ImportRequest(pkg, library.getId(),
                "X", "TEST", "100", null, UUID.randomUUID(), List.of(), false)), "unknown platform");
        assertThrows(IllegalArgumentException.class, () -> imports.importPackage(new ImportRequest(pkg, library.getId(),
                "X", "NOPE", "100", null, null, List.of(), false)), "unknown provider");
        assertThrows(IllegalArgumentException.class, () -> imports.importPackage(request(dir.resolve("src-c"), "Y", "100")),
                "a folder without manifest is no package");
        assertTrue(Files.isRegularFile(pkg.resolve("manifest.sha256")), "the package stays where it was");
        assertFalse(Files.exists(libraryDir.resolve("Unknown")));
    }

    /**
     * A damaged package is refused when checked
     */
    @Test
    void aDamagedPackageIsRefusedWhenChecked() throws Exception {
        Path pkg = packed("d");
        try (RandomAccessFile f = new RandomAccessFile(pkg.resolve("chunk_0001.tar.gz").toFile(), "rw")) {
            f.seek(20);
            f.write(f.read() ^ 0xFF);
        }
        assertThrows(PackerException.class, () -> imports.importPackage(request(pkg, "Broken", "100")));
        assertFalse(Files.exists(libraryDir.resolve("Broken")));
    }
}
