package org.fream.gamemanagement.database.game;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Game Service Interface, games of all libraries
 */
public interface GameServiceInterface {

    /**
     * Find all Games
     * @return List with GameEntities
     */
    List<? extends Game> findAll();

    /**
     * Short summary of every game for overviews, completely loaded
     * @return List of summaries
     */
    List<GameSummary> summaries();

    /**
     * Every game identified with this ID at the provider
     * Several games may share it, e.g. versions for different platforms in different libraries
     * @param providerName: String provider name, case ignored
     * @param externalId: String ID at the provider
     * @return List of games, completely loaded, usable outside a transaction, empty if none
     */
    List<? extends Game> findAllByProviderIdentifier(String providerName, String externalId);

    /**
     * Find Game by its UUID
     * @param id: UUID of the searched Game
     * @return Optional Game, completely loaded, usable outside a transaction, empty if not found
     */
    Optional<? extends Game> findById(UUID id);
    /**
     * Game exists
     * @param uuid: UUID of the game
     * @return true if it exists
     */
    boolean existsById(UUID uuid);

    /**
     * Create a Game
     * @param libraryId: UUID UUID of the Library
     * @param folderName: String Folder Name
     * @param metadata: GameMetadata GameMetadata Record Object of the Game
     * @return created Game Entity Object
     */
    Game createGame(UUID libraryId, String folderName, GameMetadata metadata);

    /**
     * Update Game Metadata for specified Game
     * @param gameId: UUID UUID of the Game
     * @param metadata: GameMetadata updated Metadata of the Game
     */
    void updateGameMetadata(UUID gameId, GameMetadata metadata);

    /**
     * Delete a Game
     * @param gameId: UUID UUID of the Game to be removed
     */
    void deleteGame(UUID gameId);

    /**
     * Save a Game Entity
     * @param game: Game as loaded by this service
     */
    void save(Game game);
}