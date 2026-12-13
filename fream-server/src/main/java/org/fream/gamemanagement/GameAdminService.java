package org.fream.gamemanagement;

import org.fream.gamemanagement.database.platform.PlatformServiceInterface;
import org.fream.api.APIException;
import org.fream.api.ApiProviderRegistryInterface;
import org.fream.api.game.AbstractGameApiProvider;
import org.fream.api.game.GameApiCapability;
import org.fream.api.game.GameProviderIdentifier;
import org.fream.api.game.ProviderGame;
import org.fream.features.savegamesynchro.entry.SaveConfigValidator;
import org.fream.features.savegamesynchro.entry.SaveEntry;
import org.fream.features.ytdownloader.YouTubeDownloadServiceInterface;
import org.fream.gamemanagement.database.executor.GameExecutorEntity;
import org.fream.gamemanagement.database.executor.GameExecutorServiceInterface;
import org.fream.gamemanagement.database.executor.Operator;
import org.fream.gamemanagement.database.executor.operators.CompatibilityRuntimeOperator;
import org.fream.gamemanagement.database.game.Game;
import org.fream.gamemanagement.database.game.GameEntity;
import org.fream.gamemanagement.database.game.GameMetadata;
import org.fream.gamemanagement.database.game.GameServiceInterface;
import org.fream.gamemanagement.database.genre.Genre;
import org.fream.gamemanagement.database.genre.GenreServiceInterface;
import org.fream.gamemanagement.database.library.LibraryEntity;
import org.fream.gamemanagement.database.library.LibraryServiceInterface;
import org.fream.gamemanagement.database.library.ScannedFolder;
import org.fream.gamemanagement.dto.OverrideGameDataForm;
import org.fream.mediamanagement.Media;
import org.fream.mediamanagement.MediaCategory;
import org.fream.mediamanagement.MediaServiceInterface;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * Admin operations on games, metadata, media and executors
 */
@Service
@Slf4j
public class GameAdminService implements GameAdminServiceInterface {

    private final GameServiceInterface gameService;
    private final GenreServiceInterface genreService;
    private final MediaServiceInterface mediaService;
    private final ApiProviderRegistryInterface apiProviderRegistry;
    private final LibraryServiceInterface libraryService;
    private final GameExecutorServiceInterface gameExecutorService;
    private final YouTubeDownloadServiceInterface youTubeDownloadService;
    private final GameSizeCache gameSizeCache;
    private final PlatformServiceInterface platformService;

    public GameAdminService(GameServiceInterface gameService,
                            GenreServiceInterface genreService,
                            MediaServiceInterface mediaService,
                            ApiProviderRegistryInterface apiProviderRegistry,
                            LibraryServiceInterface libraryService,
                            GameExecutorServiceInterface gameExecutorService,
                            YouTubeDownloadServiceInterface youTubeDownloadService,
                            GameSizeCache gameSizeCache,
                            PlatformServiceInterface platformService) {
        this.gameSizeCache = gameSizeCache;
        this.platformService = platformService;
        this.gameService = gameService;
        this.genreService = genreService;
        this.mediaService = mediaService;
        this.apiProviderRegistry = apiProviderRegistry;
        this.libraryService = libraryService;
        this.gameExecutorService = gameExecutorService;
        this.youTubeDownloadService = youTubeDownloadService;
    }

    /**
     * Full media URL of a provider
     * @param providerName: String provider
     * @param mediaIdentifier: String id at the provider
     * @param category: MediaCategory kind
     * @return String URL
     */
    @Override
    public String buildMediaUrl(String providerName, String mediaIdentifier, MediaCategory category) {
        return apiProviderRegistry.buildMediaUrl(providerName, mediaIdentifier, category);
    }

    /**
     * Downloads the media of a provider game, new genres created
     * @param providerGame: ProviderGame delivered
     * @return GameMetadata with stored media
     */
    @Override
    public GameMetadata fetchMetadataAndDownloadMedia(ProviderGame providerGame) {
        String providerName = providerGame.providerName();
        Set<UUID> genresUUID = updateGenresByNames(providerGame.genreNames());

        log.info("Processing Game from API: '{}' (hasCover={})", providerGame.title(), providerGame.coverId().isPresent());

        UUID coverMediaId = providerGame.coverId()
                .map(coverId -> {
                    log.info("Cover Image ID from API: '{}'", coverId);
                    return downloadMediaIfPresent(coverId, MediaCategory.GAME_COVER, providerName);
                })
                .orElseGet(() -> {
                    log.warn("No Cover present for '{}'", providerGame.title());
                    return null;
                });

        UUID bannerMediaId = null;
        if (!providerGame.artworkIds().isEmpty()) {
            log.info("Artwork Image ID: '{}'", providerGame.artworkIds().getFirst());
            bannerMediaId = downloadMediaIfPresent(providerGame.artworkIds().getFirst(), MediaCategory.GAME_BANNER, providerName);
        }

        Set<UUID> screenshotMediaIds = new HashSet<>();
        for (String screenshot : providerGame.screenshotIds()) {
            UUID screenshotId = downloadMediaIfPresent(screenshot, MediaCategory.GAME_SCREENSHOT, providerName);
            if (screenshotId != null) {
                screenshotMediaIds.add(screenshotId);
            }
        }

        Set<UUID> trailerMediaIds = new HashSet<>();
        if (!providerGame.trailerIds().isEmpty()) {
            if (youTubeDownloadService.isAutoDownloadEnabled()) {
                log.info("Auto-downloading trailers for '{}'...", providerGame.title());
                for (String video : providerGame.trailerIds()) {
                    UUID trailerId = downloadMediaIfPresent(video, MediaCategory.GAME_TRAILER, providerName);
                    if (trailerId != null) {
                        trailerMediaIds.add(trailerId);
                    }
                }
            } else {
                log.info("Skipping automatic trailer download for '{}' (yt_dlp_auto_download is disabled).", providerGame.title());
            }
        }

        Set<GameProviderIdentifier> providerIdentifiers = new HashSet<>();
        if (providerName != null && !providerName.isBlank()) {
            providerIdentifiers.add(new GameProviderIdentifier(providerName, providerGame.providerGameId()));
        }

        return new GameMetadata(
                providerGame.title(),
                providerGame.description(),
                providerGame.releaseYear(),
                providerGame.rating().orElse(null),
                providerIdentifiers,
                coverMediaId,
                bannerMediaId,
                null,
                genresUUID,
                screenshotMediaIds,
                trailerMediaIds
        );
    }

    /**
     * Media a provider offers for a game as URLs
     * @param providerName: String provider, main one if empty
     * @param providerGameId: String id at the provider
     * @return AvailableMediaForm per kind
     * @throws APIException provider call failed
     */
    @Override
    public AvailableMediaForm fetchAvailableMediaFromProvider(String providerName, String providerGameId) throws APIException {
        AbstractGameApiProvider provider = (providerName != null && !providerName.isBlank())
                ? apiProviderRegistry.getProvider(providerName).orElse(null)
                : null;

        if (provider == null) {
            provider = apiProviderRegistry.getActiveGameProvider();
        }

        try {
            ProviderGame game = provider.getGameDetailsById(providerGameId);
            final String name = provider.getProviderName();

            List<String> covers = game.coverId()
                    .map(id -> apiProviderRegistry.buildMediaUrl(name, id, MediaCategory.GAME_COVER))
                    .stream()
                    .toList();
            List<String> logos = provider.supportsCapability(GameApiCapability.GAME_LOGO)
                    ? mediaUrls(name, game.logoIds(), MediaCategory.GAME_LOGO)
                    : List.of();
            List<String> artworks = mediaUrls(name, game.artworkIds(), MediaCategory.GAME_BANNER);
            List<String> screenshots = provider.supportsCapability(GameApiCapability.GAME_SCREENSHOT)
                    ? mediaUrls(name, game.screenshotIds(), MediaCategory.GAME_SCREENSHOT)
                    : List.of();
            List<String> trailers = provider.supportsCapability(GameApiCapability.GAME_TRAILER)
                    ? mediaUrls(name, game.trailerIds(), MediaCategory.GAME_TRAILER)
                    : List.of();

            return new AvailableMediaForm(covers, logos, artworks, screenshots, trailers);
        } catch (Exception e) {
            log.error("Failed to fetch available media for provider ID {}", providerGameId, e);
            return new AvailableMediaForm(List.of(), List.of(), List.of(), List.of(), List.of());
        }
    }

    /**
     * Helper Method: Provider ids as URLs
     * @param providerName: String provider
     * @param ids: List of media ids
     * @param category: MediaCategory kind
     * @return List of URLs
     */
    private List<String> mediaUrls(String providerName, List<String> ids, MediaCategory category) {
        return ids.stream()
                .map(id -> apiProviderRegistry.buildMediaUrl(providerName, id, category))
                .filter(Objects::nonNull)
                .toList();
    }

    /**
     * Downloads a provider media into a game slot
     * @param gameUUID: UUID of the game
     * @param mediaIdentifier: String id or URL
     * @param category: MediaCategory kind
     * @param providerName: String provider
     * @return true if added
     */
    @Override
    @Transactional
    public boolean addMediaToGame(UUID gameUUID, String mediaIdentifier, MediaCategory category, String providerName) {
        Optional<? extends Game> gameOpt = gameService.findById(gameUUID);
        if (gameOpt.isPresent() && gameOpt.get() instanceof GameEntity game) {
            UUID mediaId = null;

            try {
                UUID candidateUuid = UUID.fromString(mediaIdentifier);
                if (mediaService.findById(candidateUuid).isPresent()) {
                    mediaId = candidateUuid;
                }
            } catch (IllegalArgumentException ignored) {
                // Not a local media UUID -> download from URL below
            }

            if (mediaId == null) {
                mediaId = downloadMediaIfPresent(mediaIdentifier, category, providerName);
            }

            if (mediaId == null) {
                return false;
            }

            switch (category.name()) {
                case "GAME_COVER" -> game.setCoverMediaId(mediaId);
                case "GAME_BANNER" -> game.setBannerMediaId(mediaId);
                case "GAME_LOGO" -> game.setLogoMediaId(mediaId);
                case "GAME_SCREENSHOT" -> {
                    if (game.getScreenshotMediaIds() == null) game.setScreenshotMediaIds(new HashSet<>());
                    game.getScreenshotMediaIds().add(mediaId);
                }
                case "GAME_TRAILER" -> {
                    if (game.getTrailerMediaIds() == null) game.setTrailerMediaIds(new HashSet<>());
                    game.getTrailerMediaIds().add(mediaId);
                }
                default -> {
                    return false;
                }
            }

            gameService.save(game);
            return true;
        }
        return false;
    }

    /**
     * Removes a media from a game and deletes it
     * @param gameUUID: UUID of the game
     * @param mediaUUID: UUID of the media
     * @param category: MediaCategory kind
     * @return true if removed
     */
    @Override
    @Transactional
    public boolean removeMediaFromGame(UUID gameUUID, UUID mediaUUID, MediaCategory category) {
        Optional<? extends Game> gameOpt = gameService.findById(gameUUID);
        if (gameOpt.isPresent() && gameOpt.get() instanceof GameEntity game) {
            boolean removedFromGame = false;

            switch (category.name()) {
                case "GAME_COVER" -> {
                    if (Objects.equals(game.getCoverMediaId(), mediaUUID)) {
                        game.setCoverMediaId(null);
                        removedFromGame = true;
                    }
                }
                case "GAME_BANNER" -> {
                    if (Objects.equals(game.getBannerMediaId(), mediaUUID)) {
                        game.setBannerMediaId(null);
                        removedFromGame = true;
                    }
                }
                case "GAME_LOGO" -> {
                    if (Objects.equals(game.getLogoMediaId(), mediaUUID)) {
                        game.setLogoMediaId(null);
                        removedFromGame = true;
                    }
                }
                case "GAME_SCREENSHOT" -> {
                    if (game.getScreenshotMediaIds() != null) {
                        removedFromGame = game.getScreenshotMediaIds().remove(mediaUUID);
                    }
                }
                case "GAME_TRAILER" -> {
                    if (game.getTrailerMediaIds() != null) {
                        removedFromGame = game.getTrailerMediaIds().remove(mediaUUID);
                    }
                }
                default -> {
                    return false;
                }
            }

            if (removedFromGame) {
                gameService.save(game);

                mediaService.deleteMedia(mediaUUID);

                log.info("Successfully deleted media {} (category {}) and removed it from game {}", mediaUUID, category, gameUUID);
                return true;
            }
        }
        return false;
    }

    /**
     * Identifies a game with a provider game and loads metadata and media
     * @param gameUUID: UUID of the game
     * @param providerName: String provider
     * @param providerGameId: String id at the provider
     * @return true if identified
     */
    @Override
    @Transactional
    public boolean identifyAndSaveGame(UUID gameUUID, String providerName, String providerGameId) {
        Optional<? extends Game> gameOpt = gameService.findById(gameUUID);

        if (gameOpt.isPresent() && gameOpt.get() instanceof GameEntity gameToUpdate) {
            try {
                AbstractGameApiProvider gameProvider = (providerName != null && !providerName.isBlank())
                        ? apiProviderRegistry.getProvider(providerName)
                        .orElseThrow(() -> new APIException("ApiProviderRegistry", "Provider not found: " + providerName))
                        : apiProviderRegistry.getActiveGameProvider();

                ProviderGame providerGame = gameProvider.getGameDetailsById(providerGameId);

                GameMetadata metadata = fetchMetadataAndDownloadMedia(providerGame);

                Set<GameProviderIdentifier> currentIdentifiers = gameToUpdate.getProviderIdentifiers();
                if (currentIdentifiers == null) {
                    currentIdentifiers = new HashSet<>();
                }
                currentIdentifiers.add(new GameProviderIdentifier(gameProvider.getProviderName(), providerGameId));

                gameToUpdate.applyMetadata(metadata);
                gameToUpdate.setProviderIdentifiers(currentIdentifiers);

                gameService.save(gameToUpdate);
                return true;
            } catch (Exception e) {
                log.error("Error at identify/update Game {}", gameUUID, e);
                return false;
            }
        }
        return false;
    }

    /**
     * Applies hand edits, save entries checked first
     * @param overrideGameData: OverrideGameDataForm, null fields unchanged
     * @return true if saved
     */
    @Override
    @Transactional
    public boolean editGame(OverrideGameDataForm overrideGameData) {
        UUID gameUUID = UUID.fromString(overrideGameData.uuid());
        Optional<? extends Game> gameOpt = gameService.findById(gameUUID);

        if (gameOpt.isPresent() && gameOpt.get() instanceof GameEntity game) {
            // Checked before anything changes
            UUID platform = overrideGameData.platformId() != null ? platformOrNull(overrideGameData.platformId()) : null;
            boolean changed = false;

            if (overrideGameData.title() != null && !overrideGameData.title().isEmpty()) {
                game.setTitle(overrideGameData.title());
                changed = true;
            }
            if (overrideGameData.description() != null && !overrideGameData.description().isEmpty()) {
                game.setDescription(overrideGameData.description());
                changed = true;
            }
            if (overrideGameData.releaseYear() != null && !overrideGameData.releaseYear().isEmpty()) {
                try {
                    game.setReleaseYear(Integer.parseInt(overrideGameData.releaseYear()));
                    changed = true;
                } catch (NumberFormatException ignored) {}
            }
            if (overrideGameData.saveEntries() != null) {
                List<SaveEntry> entries = List.copyOf(overrideGameData.saveEntries());
                SaveConfigValidator.validateEntries(entries, knownPathVariables(), false);
                game.setSaveEntries(new ArrayList<>(entries));
                changed = true;
            }
            if (overrideGameData.platformId() != null) {
                game.setPlatformId(platform);
                changed = true;
            }
            if (overrideGameData.execPath() != null && !overrideGameData.execPath().isEmpty()) {
                game.setExecPath(overrideGameData.execPath());
                changed = true;
            }
            if (overrideGameData.genres() != null && !overrideGameData.genres().isEmpty()) {
                Set<UUID> genres = updateGenresByNames(overrideGameData.genres());
                if (!genres.isEmpty()) {
                    if (game.getGenresUUID() == null) {
                        game.setGenresUUID(new HashSet<>(genres));
                    } else {
                        try {
                            game.getGenresUUID().clear();
                            game.getGenresUUID().addAll(genres);
                        } catch (UnsupportedOperationException e) {
                            game.setGenresUUID(new HashSet<>(genres));
                        }
                    }
                    changed = true;
                }
            }

            if (changed) {
                gameService.save(game);
            }
            return true;
        }
        return false;
    }

    /**
     * The platform of an id given by an admin: empty means none
     * @throws IllegalArgumentException not an id of a platform
     */
    private UUID platformOrNull(String id) {
        if (id.isBlank()) return null;
        UUID uuid;
        try {
            uuid = UUID.fromString(id.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Unknown platform");
        }
        if (platformService.findById(uuid).isEmpty()) throw new IllegalArgumentException("Unknown platform");
        return uuid;
    }

    /**
     * Path variables a game's save entry may use: those defined by any execution plan, whether the executor the
     * player picks defines it, the client reports at sync time, "executor X does not know {USER_HOME}".
     */
    @Override
    public Set<String> knownPathVariables() {
        Set<String> names = new HashSet<>();
        for (var exec : gameExecutorService.findAll()) {
            if (exec.getExecutionPlan() != null) {
                names.addAll(exec.getExecutionPlan().pathVariables().keySet());
            }
        }
        return names;
    }

    /**
     * Removes a game and remembers its folder as ignored
     * @param gameUUID: UUID of the game
     * @return true if found
     */
    @Override
    @Transactional
    public boolean ignoreGame(UUID gameUUID) {
        Optional<? extends Game> gameOpt = gameService.findById(gameUUID);
        if (gameOpt.isPresent() && gameOpt.get() instanceof GameEntity gameToIgnore) {
            LibraryEntity library = gameToIgnore.getLibrary();
            String titleToIgnore = gameToIgnore.getTitle();

            if (library != null) {
                library.getGamesUUIDs().remove(gameToIgnore.getId());
                Iterator<ScannedFolder> iterator = library.getScannedFolderNames().iterator();
                while (iterator.hasNext()) {
                    ScannedFolder next = iterator.next();
                    if (next.uuid() != null && next.uuid().equals(gameToIgnore.getId().toString())) {
                        ScannedFolder updatedNext = new ScannedFolder(null, next.folderName());
                        iterator.remove();
                        library.getScannedFolderNames().add(updatedNext);
                        break;
                    }
                }
                libraryService.save(library);
            }

            gameService.deleteGame(gameToIgnore.getId());
            log.info("Added {} to ignored Games", titleToIgnore);
            return true;
        }
        return false;
    }

    /**
     * Links an executor to a game in both directions
     * @param executorUUID: UUID of the executor
     * @param gameUUID: UUID of the game
     * @return true if linked
     */
    @Override
    @Transactional
    public boolean addExecutorToGame(UUID executorUUID, UUID gameUUID) {
        Optional<? extends Game> gameOpt = gameService.findById(gameUUID);
        Optional<? extends GameExecutorEntity> gameExecOpt = gameExecutorService.findById(executorUUID)
                .map(GameExecutorEntity.class::cast);

        if (gameOpt.isPresent() && gameExecOpt.isPresent() && gameOpt.get() instanceof GameEntity game) {
            GameExecutorEntity gameExecutor = gameExecOpt.get();

            game.getGameExecuterUUIDs().add(executorUUID);
            gameExecutor.getGamesUUIDs().add(gameUUID);

            gameService.save(game);
            gameExecutorService.save(gameExecutor);
            return true;
        }
        return false;
    }

    /**
     * Unlinks an executor from a game in both directions
     * @param executorUUID: UUID of the executor
     * @param gameUUID: UUID of the game
     * @return true if unlinked
     */
    @Override
    @Transactional
    public boolean removeExecutorFromGame(UUID executorUUID, UUID gameUUID) {
        Optional<? extends Game> gameOpt = gameService.findById(gameUUID);
        Optional<? extends GameExecutorEntity> gameExecOpt = gameExecutorService.findById(executorUUID)
                .map(GameExecutorEntity.class::cast);

        if (gameOpt.isPresent() && gameExecOpt.isPresent() && gameOpt.get() instanceof GameEntity game) {
            GameExecutorEntity gameExecutor = gameExecOpt.get();

            game.getGameExecuterUUIDs().remove(executorUUID);
            gameExecutor.getGamesUUIDs().remove(gameUUID);

            gameService.save(game);
            gameExecutorService.save(gameExecutor);
            return true;
        }
        return false;
    }

    /**
     * Genre ids of names, missing ones created
     * @param names: Set of genre names
     * @return Set of ids
     */
    @Override
    public Set<UUID> updateGenresByNames(Set<String> names) {
        Set<UUID> genresUUIDs = new HashSet<>();
        for (String name : names) {
            Optional<? extends Genre> genresOpt = genreService.findByName(name);
            if (genresOpt.isEmpty()) {
                Genre genre = genreService.createGenre(name);
                genresUUIDs.add(genre.getId());
            } else {
                genresUUIDs.add(genresOpt.get().getId());
            }
        }
        return genresUUIDs;
    }

    /**
     * All executors with their games as JSON maps
     * @return Map executor id to data
     */
    @Override
    @Transactional(readOnly = true)
    public Map<String, Map<String, Object>> buildAllExecutorsMap() {
        Map<String, Map<String, Object>> executorMap = new HashMap<>();
        for (var exec : gameExecutorService.findAll()) {
            Map<String, Object> execData = mapExecutorData(exec);
            if (execData != null) {
                executorMap.put(exec.getId().toString(), execData);
            }
        }
        return executorMap;
    }

    /**
     * Caches executors, genres and platforms while building many game maps
     */
    private final class GameDataContext {
        private final Map<UUID, Map<String, Object>> executors = new HashMap<>();
        private final Map<UUID, String> genreNames = new HashMap<>();
        private final Map<UUID, Optional<String>> platformNames = new HashMap<>();

        private GameDataContext(boolean loadAll) {
            if (loadAll) {
                for (var exec : gameExecutorService.findAll()) {
                    Map<String, Object> data = mapExecutorDataForGame(exec);
                    if (data != null) executors.put(exec.getId(), data);
                }
                for (Genre genre : genreService.findAll()) {
                    genreNames.put(genre.getId(), genre.getName());
                }
            }
        }

        /**
         * Helper Method: Cached executor data
         * @param id: UUID of the executor
         * @return Map of data, null if gone
         */
        private Map<String, Object> executor(UUID id) {
            return executors.computeIfAbsent(id, key -> gameExecutorService.findById(key)
                    .map(GameAdminService.this::mapExecutorDataForGame)
                    .orElse(null));
        }

        /**
         * Helper Method: Cached platform name
         * @param id: UUID of the platform
         * @return String name, null if gone
         */
        private String platformName(UUID id) {
            return platformNames.computeIfAbsent(id, key -> platformService.findById(key).map(p -> p.getName()))
                    .orElse(null);
        }

        /**
         * Helper Method: Cached genre name
         * @param id: UUID of the genre
         * @return String name, null if gone
         */
        private String genreName(UUID id) {
            return genreNames.computeIfAbsent(id, key -> {
                List<String> names = genreService.findNamesByUUIDs(List.of(key));
                return names.isEmpty() ? null : names.getFirst();
            });
        }
    }

    /**
     * Data of many games at once, game list: executors and genres are loaded once for all, call inside a transaction
     */
    @Override
    @Transactional
    public Map<String, Map<String, Object>> buildGameDataMaps(Collection<? extends Game> games) {
        GameDataContext context = new GameDataContext(true);
        Map<String, Map<String, Object>> result = new HashMap<>();
        for (Game game : games) {
            result.put(game.getId().toString(), buildGameDataMap(game, context));
        }
        return result;
    }

    /**
     * Data of one game as JSON map
     * @param game: Game to map
     * @return Map of game data
     */
    @Override
    @Transactional
    public Map<String, Object> buildGameDataMap(Game game) {
        return buildGameDataMap(game, new GameDataContext(false));
    }

    /**
     * Helper Method: Data of one game with a shared cache
     * @param game: Game to map
     * @param context: GameDataContext cache
     * @return Map of game data
     */
    private Map<String, Object> buildGameDataMap(Game game, GameDataContext context) {
        Map<String, Map<String, Object>> executorMap = new HashMap<>();

        for (UUID execUUID : game.getGameExecuterUUIDs()) {
            Map<String, Object> execData = context.executor(execUUID);
            if (execData != null) {
                executorMap.put(execUUID.toString(), execData);
            }
        }

        Map<String, Object> gameData = new HashMap<>();
        gameData.put("title", game.getTitle());
        gameData.put("description", game.getDescription());
        gameData.put("releaseYear", String.valueOf(game.getReleaseYear()));
        gameData.put("rating", game.getRating());

        if (game instanceof GameEntity gameEntity && gameEntity.getLibrary() != null) {
            gameData.put("libraryName", gameEntity.getLibrary().getName());
            gameData.put("libraryUUID", gameEntity.getLibrary().getId().toString());
        }

        gameData.put("gameExecutors", executorMap);
        gameData.put("platformId", game.getPlatformId() != null ? game.getPlatformId().toString() : null);
        gameData.put("platformName", game.getPlatformId() != null ? context.platformName(game.getPlatformId()) : null);
        gameData.put("tagIds", game.getTagIds().stream().map(UUID::toString).sorted().toList());
        gameData.put("mntPath", game.getMntPath());
        gameData.put("mntSize", String.valueOf(gameSizeCache.sizeOf(game)));

        gameData.put("coverMediaId", game.getCoverMediaId() != null ? game.getCoverMediaId().toString() : null);
        gameData.put("bannerMediaId", game.getBannerMediaId() != null ? game.getBannerMediaId().toString() : null);
        gameData.put("logoMediaId", game.getLogoMediaId() != null ? game.getLogoMediaId().toString() : null);

        gameData.put("screenshotMediaIds", game.getScreenshotMediaIds() != null
                ? game.getScreenshotMediaIds().stream().map(UUID::toString).toList()
                : List.of());
        gameData.put("trailerMediaIds", game.getTrailerMediaIds() != null
                ? game.getTrailerMediaIds().stream().map(UUID::toString).toList()
                : List.of());

        gameData.put("identified", game.isIdentified());
        gameData.put("providerIdentifiers", game.getProviderIdentifiers() != null
                ? game.getProviderIdentifiers().stream()
                .map(id -> Map.of("providerName", id.providerName(), "externalId",
                        id.externalId()))
                .toList()
                : List.of());

        if (game.getGenresUUID() == null || game.getGenresUUID().isEmpty()) {
            gameData.put("genres", "");
        } else {
            gameData.put("genres", String.join(", ", game.getGenresUUID().stream()
                    .map(context::genreName)
                    .filter(java.util.Objects::nonNull)
                    .sorted()
                    .toList()));
        }

        gameData.put("saveEntries", game.getSaveEntries());
        gameData.put("execPath", game.getExecPath());
        return gameData;
    }

    /**
     * Helper Method: Downloads a provider media if an id is given
     * @param imageIdOrUrl: String id or URL
     * @param category: MediaCategory kind
     * @param providerName: String provider
     * @return UUID of the stored media, null if none or failed
     */
    private UUID downloadMediaIfPresent(String imageIdOrUrl, MediaCategory category, String providerName) {
        if (imageIdOrUrl == null || imageIdOrUrl.isBlank()) {
            log.warn("downloadMediaIfPresent called with empty identifier for category {}", category);
            return null;
        }
        try {
            if (category == MediaCategory.GAME_TRAILER || imageIdOrUrl.contains("youtube.com") || imageIdOrUrl.contains("youtu.be")) {
                log.info("Downloading YouTube trailer for category {}: {}", category, imageIdOrUrl);
                Media media = youTubeDownloadService.downloadAndSaveYouTubeVideo(imageIdOrUrl, category);
                return media != null ? media.getId() : null;
            }

            String url = apiProviderRegistry.buildMediaUrl(providerName, imageIdOrUrl, category);

            if (url == null || url.isBlank()) {
                log.warn("Provider returned empty URL for identifier {} and category {}", imageIdOrUrl, category);
                return null;
            }

            log.debug("Downloading media ({}) from URL: {}", category, url);
            Media media = mediaService.downloadAndSaveFromUrl(url, category);

            if (media != null) {
                log.debug("Successfully downloaded and saved media with UUID: {}", media.getId());
                return media.getId();
            } else {
                log.error("mediaService.downloadAndSaveFromUrl returned NULL for URL: {}", url);
                return null;
            }
        } catch (Exception e) {
            log.error("Failed to download media {} for category {}", imageIdOrUrl, category, e);
            return null;
        }
    }

    /**
     * Executor data inside a game entry: without the list of all games using the executor, that list is the same
     * for every game of the executor and made the game list grow with the square of the number of games
     */
    @Override
    public Map<String, Object> mapExecutorDataForGame(org.fream.gamemanagement.database.executor.GameExecutor exec) {
        Map<String, Object> data = mapExecutorData(exec);
        if (data != null) data.remove("gameUUIDs");
        return data;
    }

    /**
     * Executor with the games using it as JSON map
     * @param exec: GameExecutor to map
     * @return Map of executor data
     */
    @Override
    public Map<String, Object> mapExecutorData(org.fream.gamemanagement.database.executor.GameExecutor exec) {
        String uuid = exec.getId().toString();
        String name = exec.getName() != null ? exec.getName() : "Unnamed Executor";
        Operator operator = exec.getOperator();
        if (operator == null) return null;

        List<String> gmUUIDs = exec.getGamesUUIDs() != null
                ? exec.getGamesUUIDs().stream().map(UUID::toString).toList()
                : List.of();

        Map<String, Object> execData = new HashMap<>();
        execData.put("id", uuid);
        execData.put("name", name);
        execData.put("gameUUIDs", gmUUIDs);
        execData.put("operatorName", operator.getInfoName());
        execData.put("operatorType", operator.getType());
        execData.put("tag", operator.getTag());
        execData.put("hostOs", operator.getHostOs() != null ? operator.getHostOs().name() : "");
        execData.put("platformIds", exec.getPlatformIds() != null
                ? exec.getPlatformIds().stream().map(UUID::toString).sorted().toList()
                : List.of());
        execData.put("executionPlan", exec.getExecutionPlan());

        if (operator instanceof CompatibilityRuntimeOperator compatOp) {
            List<String> runtimeIds = compatOp.getRuntimeIds() != null
                    ? compatOp.getRuntimeIds().stream().map(UUID::toString).toList()
                    : List.of();
            List<String> runtimeNames = compatOp.getRuntimeNames() != null
                    ? compatOp.getRuntimeNames()
                    : List.of();
            execData.put("runtimeIds", runtimeIds);
            execData.put("runtimeNames", runtimeNames);
        } else {
            execData.put("runtimeIds", List.of());
            execData.put("runtimeNames", List.of());
        }

        return execData;
    }
}