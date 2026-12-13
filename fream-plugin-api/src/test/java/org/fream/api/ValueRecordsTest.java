package org.fream.api;

import org.fream.api.game.GameProviderIdentifier;
import org.fream.gamemanagement.database.library.ScannedFolder;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/**
 * Tests of the small value records of the API
 */
class ValueRecordsTest {

    /**
     * Provider identifiers compare by value, also with nulls
     */
    @Test
    void identifiersAreValuesAlsoWithNulls() {
        assertEquals(new GameProviderIdentifier("IGDB", "1"), new GameProviderIdentifier("IGDB", "1"));
        assertNotEquals(new GameProviderIdentifier("IGDB", "1"), new GameProviderIdentifier("igdb", "1"));
        assertEquals(new GameProviderIdentifier(null, null), new GameProviderIdentifier(null, null));

        Set<GameProviderIdentifier> set = new HashSet<>();
        set.add(new GameProviderIdentifier("STEAM", "10"));
        set.add(new GameProviderIdentifier("STEAM", "10"));
        assertEquals(1, set.size());
    }

    /**
     * Scanned folders without game differ by name
     */
    @Test
    void scannedFoldersWithoutGameAreDistinctByName() {
        Set<ScannedFolder> set = new HashSet<>(Set.of(new ScannedFolder(null, "a"), new ScannedFolder(null, "b")));
        set.add(new ScannedFolder(null, "a"));
        assertEquals(2, set.size());
    }
}
