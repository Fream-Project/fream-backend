package org.fream.gamemanagement;

import org.fream.api.game.GameProviderIdentifier;
import org.fream.gamemanagement.database.game.GameEntity;
import org.fream.gamemanagement.database.game.GameMetadata;
import org.fream.gamemanagement.database.library.LibraryEntity;
import org.fream.gamemanagement.database.library.ScannedFolder;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The plugin API's value records, no JPA annotations are stored through the server's META-INF/orm.xml with the same
 * columns as before
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class EmbeddedValuesPersistenceTest {

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private JdbcTemplate jdbc;

    /**
     * Provider identifiers are stored and read back
     */
    @Test
    void providerIdentifiersAreStoredAndReadBack() {
        GameMetadata metadata = new GameMetadata("Stray", "Cat", 2022, 81.0,
                Set.of(new GameProviderIdentifier("IGDB", "119277"), new GameProviderIdentifier("STEAM", "1332010")),
                null, null, null, Set.of(), Set.of(), Set.of());
        LibraryEntity library = new LibraryEntity();
        library.setName("lib");
        library.setFolderPath("/games");
        entityManager.persist(library);
        GameEntity game = GameEntity.create(library, "Stray", metadata);
        entityManager.persist(game);
        entityManager.flush();
        entityManager.clear();

        GameEntity loaded = entityManager.find(GameEntity.class, game.getId());
        assertEquals(Set.of(new GameProviderIdentifier("IGDB", "119277"), new GameProviderIdentifier("STEAM", "1332010")),
                loaded.getProviderIdentifiers());
        assertEquals(Optional.of("1332010"), loaded.getIdentifierForProvider("steam"), "provider name case-insensitive");
        assertEquals(Optional.empty(), loaded.getIdentifierForProvider("GOG"));
        assertEquals(Optional.empty(), loaded.getIdentifierForProvider(null));
        assertTrue(loaded.isIdentified());

        // Same columns as with the former @Embeddable class
        Map<String, Object> row = jdbc.queryForMap(
                "SELECT provider_name, external_id FROM game_provider_identifiers WHERE game_id = ? AND provider_name = 'IGDB'",
                game.getId());
        assertEquals("119277", row.get("EXTERNAL_ID"));
    }

    /**
     * Scanned folders keep null game ids and special names
     */
    @Test
    void scannedFoldersKeepNullGameIdsAndSpecialNames() {
        LibraryEntity library = new LibraryEntity();
        library.setName("lib");
        library.setFolderPath("/games");
        library.getScannedFolderNames().add(new ScannedFolder("6b0f1c1e-0000-0000-0000-000000000001", "Kart Racer 8 Deluxe"));
        library.getScannedFolderNames().add(new ScannedFolder(null, "ignored game"));
        library.getScannedFolderNames().add(new ScannedFolder(null, "Ünïcödé & 'quotes' (x86)"));
        entityManager.persist(library);
        entityManager.flush();
        entityManager.clear();

        LibraryEntity loaded = entityManager.find(LibraryEntity.class, library.getId());
        assertEquals(Set.of(
                new ScannedFolder("6b0f1c1e-0000-0000-0000-000000000001", "Kart Racer 8 Deluxe"),
                new ScannedFolder(null, "ignored game"),
                new ScannedFolder(null, "Ünïcödé & 'quotes' (x86)")), loaded.getScannedFolderNames());
        assertEquals(3, jdbc.queryForObject(
                "SELECT COUNT(*) FROM library_scanned_folders WHERE library_id = ? AND folder_name IS NOT NULL",
                Integer.class, library.getId()));
    }

    /**
     * Game without identifiers is not identified
     */
    @Test
    void gameWithoutIdentifiersIsNotIdentified() {
        LibraryEntity library = new LibraryEntity();
        library.setName("lib");
        library.setFolderPath("/games");
        entityManager.persist(library);
        GameEntity game = GameEntity.create(library, "Unknown",
                new GameMetadata("Unknown", "", 0, null, null, null, null, null, null, null, null));
        entityManager.persist(game);
        entityManager.flush();
        entityManager.clear();

        GameEntity loaded = entityManager.find(GameEntity.class, game.getId());
        assertTrue(loaded.getProviderIdentifiers().isEmpty());
        assertEquals(Boolean.FALSE, loaded.isIdentified());
    }
}
