package org.fream.gamemanagement.database.game;

import org.fream.api.game.GameProviderIdentifier;

import java.util.Set;
import java.util.UUID;

/**
 * Record of GameMetadata
 * @param title Name of the Game
 * @param description Description of the Game
 * @param releaseYear Release Year of the Game
 * @param rating Rating of the Game
 * @param providerIdentifiers Metadata Provider Identifier of the Game
 * @param coverMediaId Cover UUID of the Game Cover at the Media Backend
 * @param bannerMediaId Banner UUID of the Game Banner at the Media Backend
 * @param logoMediaId Logo UUID of the Game Logo at the Media Backend
 * @param genreUuids Genre UUIDs the Game is associated with
 * @param screenshotMediaIds Screenshot UUIDs of the Game Screenshots at the Media Backend
 * @param trailerMediaIds Trailer UUIDs of the Game Trails at the Media Backend
 */
public record GameMetadata(
        String title,
        String description,
        int releaseYear,
        Double rating,
        Set<GameProviderIdentifier> providerIdentifiers,
        UUID coverMediaId,
        UUID bannerMediaId,
        UUID logoMediaId,
        Set<UUID> genreUuids,
        Set<UUID> screenshotMediaIds,
        Set<UUID> trailerMediaIds
) {}