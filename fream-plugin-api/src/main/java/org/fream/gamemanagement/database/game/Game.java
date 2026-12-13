package org.fream.gamemanagement.database.game;

import org.fream.api.game.GameProviderIdentifier;
import org.fream.features.savegamesynchro.entry.SaveEntry;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Interface for the Games itself
 */
public interface Game {

    /**
     * Get Game UUID
     * @return UUID of the Game
     */
    UUID getId();

    /**
     * Get Title of the Game
     * @return Title of the Game as String
     */
    String getTitle();

    /**
     * Check if Game is identified with a Metadata Service
     * @return Boolean of its State
     */
    Boolean isIdentified();

    /**
     * Get a Set with the Identified Game Metadata Provider and the ID there
     * @return Set of GameProviderIdentifier
     */
    Set<GameProviderIdentifier> getProviderIdentifiers();

    /**
     * Get the external ID of a Game at a specified Metadata Provider
     * @param providerName Name of the Metadata Provider
     * @return Optional String with the Game ID at the Provider
     */
    default Optional<String> getIdentifierForProvider(String providerName) {
        if (getProviderIdentifiers() == null || providerName == null) {
            return Optional.empty();
        }
        return getProviderIdentifiers().stream()
                .filter(id -> providerName.equalsIgnoreCase(id.providerName()))
                .map(GameProviderIdentifier::externalId)
                .findFirst();
    }

    /**
     * Get the Description of the Game
     * @return Description as String
     */
    String getDescription();

    /**
     * Get the Release Year of the Game
     * @return Release Year as Integer
     */
    int getReleaseYear();

    /**
     * Get Rating of the Game
     * @return Rating as Double
     */
    Double getRating();

    /**
     * Get the name of the folder containing the game inside the library path
     * @return Folder-Name as String
     */
    String getFolderName();

    /**
     * Save entries of the game, places on the player machine synchronised with the cloud
     * Paths use the placeholders of the execution plans, the client resolves them
     * An execution plan can add to or replace them, see ExecutionPlanForm saveEntriesMode
     * @return List of save entries, never null
     */
    List<SaveEntry> getSaveEntries();

    /**
     * Platform the game runs on natively, see Platform
     * @return UUID of the platform, null when not set
     */
    UUID getPlatformId();

    /**
     * Get the path of the Executable File of the Game inside the Game-Folder
     * @return String with the Executable Path
     */
    String getExecPath();

    /**
     * Get the Set of the Executor UUIDs the Game is connected to
     * @return Set of Game Executor UUIDs
     */
    Set<UUID> getGameExecuterUUIDs();

    /**
     * Get the Set of the Genre UUIDs associated with the Game
     * @return Set of Genre UUIDs
     */
    Set<UUID> getGenresUUID();

    /**
     * Admin tags on the game, e.g. age ratings, roles can deny tags
     * @return Set of tag ids
     */
    Set<UUID> getTagIds();

    /**
     * Library the game lies in
     * @return UUID of the library, null if none
     */
    UUID getLibraryId();

    /**
     * Get the UUID of the Game Cover Media
     * @return Media UUID of the Game Cover at the Media Backend
     */
    UUID getCoverMediaId();

    /**
     * Get the UUID of the Game Banner Media
     * @return Media UUID of the Game Banner at the Media Backend
     */
    UUID getBannerMediaId();

    /**
     * Get the UUID of the Game Logo Media
     * @return Media UUID of the Game Logo at the Media Backend
     */
    UUID getLogoMediaId();

    /**
     * Get the Set of the Screenshot Media UUIDs associated with the Game
     * @return Set of Screenshot Media UUIDs
     */
    Set<UUID> getScreenshotMediaIds();

    /**
     * Get the Set of the Trailer Media UUIDs associated with the Game
     * @return Set of Trailer Media UUIDs
     */
    Set<UUID> getTrailerMediaIds();

    /**
     * Get the path of the full folder containing the game
     * @return Folder-Path as String
     */
    String getMntPath();

    /**
     * Get the Size of the Game in MB
     * @return Size as Float
     */
    float getSize();
}