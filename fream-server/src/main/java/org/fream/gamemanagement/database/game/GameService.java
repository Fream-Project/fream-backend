package org.fream.gamemanagement.database.game;

import org.fream.events.CoreEvents;
import org.fream.events.FreamEvents;
import org.fream.gamemanagement.database.library.LibraryEntity;
import org.fream.gamemanagement.database.library.LibraryRepository;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.Hibernate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Optional;
import java.util.UUID;

/**
 * Implementation of the Game Service Interface
 */
@Service
@Slf4j
public class GameService implements GameServiceInterface {

    private final FreamEvents events;

    private final GameRepository gameRepository;
    private final LibraryRepository libraryRepository;

    public GameService(GameRepository gameRepository, LibraryRepository libraryRepository,
                       FreamEvents events) {
        this.events = events;
        this.gameRepository = gameRepository;
        this.libraryRepository = libraryRepository;
    }

    /**
     * All games
     * @return List of games
     */
    @Override
    public List<GameEntity> findAll() {
        return gameRepository.findAll();
    }

    /**
     * Summary of every game for overviews
     * @return List of summaries
     */
    @Override
    @Transactional(readOnly = true)
    public List<GameSummary> summaries() {
        return gameRepository.findAll().stream().map(g -> new GameSummary(g.getId(), g.getTitle(), g.getPlatformId(),
                g.getLibrary() == null ? null : g.getLibrary().getId(), g.getFolderName(),
                g.getProviderIdentifiers() == null ? Set.of() : new HashSet<>(g.getProviderIdentifiers()))).toList();
    }

    /**
     * Games identified with an id at a provider, completely loaded
     * @param providerName: String provider, case ignored
     * @param externalId: String id at the provider
     * @return List of games
     */
    @Override
    @Transactional(readOnly = true)
    public List<GameEntity> findAllByProviderIdentifier(String providerName, String externalId) {
        List<GameEntity> games = gameRepository.findAllByProviderIdentifier(providerName, externalId);
        games.forEach(GameService::loadCollections);
        return games;
    }

    /**
     * Game by id, completely loaded
     * @param id: UUID of the game
     * @return Optional game
     */
    @Override
    @Transactional(readOnly = true)
    public Optional<GameEntity> findById(UUID id) {
        Optional<GameEntity> game = gameRepository.findById(id);
        game.ifPresent(GameService::loadCollections);
        return game;
    }

    /**
     * Helper Method: Loads the lazy collections so the game is readable after the transaction
     * Plugins read games in event listeners outside of any transaction
     */
    private static void loadCollections(GameEntity game) {
        Hibernate.initialize(game.getProviderIdentifiers());
        Hibernate.initialize(game.getGameExecuterUUIDs());
        Hibernate.initialize(game.getGenresUUID());
        Hibernate.initialize(game.getTagIds());
        Hibernate.initialize(game.getScreenshotMediaIds());
        Hibernate.initialize(game.getTrailerMediaIds());
    }

    /**
     * Game exists
     * @param uuid: UUID of the game
     * @return true if it exists
     */
    @Override
    public boolean existsById(UUID uuid) {
        return gameRepository.existsById(uuid);
    }

    /**
     * Creates a game in a library and announces GameAdded
     * @param libraryId: UUID of the library
     * @param folderName: String folder of the game
     * @param metadata: GameMetadata of the game
     * @return Game created
     * @throws IllegalArgumentException unknown library
     */
    @Override
    @Transactional
    public Game createGame(UUID libraryId, String folderName, GameMetadata metadata) {
        // Library Exists?
        LibraryEntity library = libraryRepository.findById(libraryId)
                .orElseThrow(() -> new IllegalArgumentException("Library not found: " + libraryId));

        // Create Game Object
        GameEntity game = GameEntity.create(library, folderName, metadata);
        game.setPlatformId(library.getDefaultPlatformId());

        // Return saved Game Entity
        return gameRepository.save(game);
    }

    /**
     * Applies new metadata to a game
     * @param gameId: UUID of the game
     * @param metadata: GameMetadata new values
     */
    @Override
    @Transactional
    public void updateGameMetadata(UUID gameId, GameMetadata metadata) {
        gameRepository.findById(gameId).ifPresent(game -> {
            // If game is present at DB -> apply new Metadata
            game.applyMetadata(metadata);
            // Save edited Game
            gameRepository.save(game);
            events.publish(new CoreEvents.GameUpdated(gameId));
        });
    }

    /**
     * Deletes a game, announces GameRemoved
     * @param gameId: UUID of the game
     */
    @Override
    @Transactional
    public void deleteGame(UUID gameId) {
        gameRepository.deleteById(gameId);
        events.publish(new CoreEvents.GameRemoved(gameId));
    }

    /**
     * Saves a game loaded by this service
     * @param game: Game to save
     * @throws IllegalArgumentException game not loaded by this service
     */
    @Override
    @Transactional
    public void save(Game game) {
        if (!(game instanceof GameEntity entity)) {
            throw new IllegalArgumentException("Game " + game.getId() + " was not loaded by the GameService");
        }
        boolean created = entity.getId() == null;
        gameRepository.save(entity);
        events.publish(created ? new CoreEvents.GameAdded(entity.getId()) : new CoreEvents.GameUpdated(entity.getId()));
    }
}