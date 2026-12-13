package org.fream.gamemanagement;

import org.fream.api.APIException;
import org.fream.api.game.ProviderGame;
import org.fream.gamemanagement.database.game.Game;
import org.fream.gamemanagement.database.game.GameMetadata;
import org.fream.gamemanagement.dto.OverrideGameDataForm;
import org.fream.mediamanagement.MediaCategory;

import java.util.*;

/**
 * Public operations of GameAdminService for controllers, services and plugins
 */
public interface GameAdminServiceInterface {

    /**
     * Media of a game offered by a metadata provider, URLs or identifiers per kind
     */
    record AvailableMediaForm(
            List<String> covers,
            List<String> logos,
            List<String> artworks,
            List<String> screenshots,
            List<String> trailers
    ) {}

    /**
     * Full media URL of a provider
     * @param providerName: String name of the provider
     * @param mediaIdentifier: String id of the media at the provider
     * @param category: MediaCategory kind of media
     * @return String media URL
     */
    String buildMediaUrl(String providerName, String mediaIdentifier, MediaCategory category);

    /**
     * Downloads the media of a provider game, new genres get created
     * @param providerGame: ProviderGame delivered by the provider
     * @return GameMetadata with the stored media
     */
    GameMetadata fetchMetadataAndDownloadMedia(ProviderGame providerGame);

    /**
     * Media the provider offers for a game
     * @param providerName: String name of the provider
     * @param providerGameId: String id of the game at the provider
     * @return AvailableMediaForm per kind
     * @throws APIException provider call failed
     */
    AvailableMediaForm fetchAvailableMediaFromProvider(String providerName, String providerGameId) throws APIException;

    /**
     * Downloads a provider media and adds it to a game
     * @param gameUUID: UUID of the game
     * @param mediaIdentifier: String id of the media at the provider
     * @param category: MediaCategory kind of media
     * @param providerName: String name of the provider
     * @return true if added
     */
    boolean addMediaToGame(UUID gameUUID, String mediaIdentifier, MediaCategory category, String providerName);

    /**
     * Removes a media from a game
     * @param gameUUID: UUID of the game
     * @param mediaUUID: UUID of the media
     * @param category: MediaCategory kind of media
     * @return true if removed
     */
    boolean removeMediaFromGame(UUID gameUUID, UUID mediaUUID, MediaCategory category);

    /**
     * Identifies a game by a provider game and loads its metadata
     * @param gameUUID: UUID of the game
     * @param providerName: String name of the provider
     * @param providerGameId: String id of the game at the provider
     * @return true if identified
     */
    boolean identifyAndSaveGame(UUID gameUUID, String providerName, String providerGameId);

    /**
     * Overrides game data by hand
     * @param overrideGameData: OverrideGameDataForm with the new values
     * @return true if saved
     */
    boolean editGame(OverrideGameDataForm overrideGameData);

    /**
     * Path variables a save entry may use, those defined by any execution plan
     * Client reports at sync time if the picked executor does not know one
     * @return Set of variable names
     */
    Set<String> knownPathVariables();

    /**
     * Marks a game as ignored, scans skip it
     * @param gameUUID: UUID of the game
     * @return true if found
     */
    boolean ignoreGame(UUID gameUUID);

    /**
     * Links an executor to a game
     * @param executorUUID: UUID of the executor
     * @param gameUUID: UUID of the game
     * @return true if linked
     */
    boolean addExecutorToGame(UUID executorUUID, UUID gameUUID);

    /**
     * Unlinks an executor from a game
     * @param executorUUID: UUID of the executor
     * @param gameUUID: UUID of the game
     * @return true if unlinked
     */
    boolean removeExecutorFromGame(UUID executorUUID, UUID gameUUID);

    /**
     * Genres by name, missing ones created
     * @param names: Set of genre names
     * @return Set of genre ids
     */
    Set<UUID> updateGenresByNames(Set<String> names);

    /**
     * All executors as JSON maps
     * @return Map executor id to data
     */
    Map<String, Map<String, Object>> buildAllExecutorsMap();

    /**
     * Data of many games at once for the game list, executors and genres loaded once
     * @param games: Collection of games
     * @return Map game id to data
     */
    Map<String, Map<String, Object>> buildGameDataMaps(Collection<? extends Game> games);

    /**
     * Data of one game as JSON map
     * @param game: Game to map
     * @return Map of game data
     */
    Map<String, Object> buildGameDataMap(Game game);

    /**
     * Executor data inside a game entry, without the list of all its games
     * That list made the game list grow with the square of the number of games
     * @param exec: GameExecutor to map
     * @return Map of executor data
     */
    Map<String, Object> mapExecutorDataForGame(org.fream.gamemanagement.database.executor.GameExecutor exec);

    /**
     * Executor data with all games using it
     * @param exec: GameExecutor to map
     * @return Map of executor data
     */
    Map<String, Object> mapExecutorData(org.fream.gamemanagement.database.executor.GameExecutor exec);
}
