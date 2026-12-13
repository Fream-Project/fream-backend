package org.fream.gamemanagement.database.game;

import org.fream.api.game.GameProviderIdentifier;

import java.util.Set;
import java.util.UUID;

/**
 * Few facts of a game an overview needs, usable outside a transaction
 * @param id: UUID of the game
 * @param title: String title
 * @param platformId: UUID platform, null when not set
 * @param libraryId: UUID library, null when unknown
 * @param folderName: String folder in the library
 * @param providerIdentifiers: Set of ids at the metadata providers
 */
public record GameSummary(UUID id, String title, UUID platformId, UUID libraryId, String folderName,
                          Set<GameProviderIdentifier> providerIdentifiers) {
    /**
     * Copies the identifiers, null becomes empty
     */
    public GameSummary {
        providerIdentifiers = providerIdentifiers == null ? Set.of() : Set.copyOf(providerIdentifiers);
    }
}
