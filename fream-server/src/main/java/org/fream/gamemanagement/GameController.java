package org.fream.gamemanagement;

import org.fream.api.APIException;
import org.fream.api.ApiProviderRegistryInterface;
import org.fream.api.dto.GameResultForm;
import org.fream.api.game.AbstractGameApiProvider;
import org.fream.authentication.JwtAuthenticationFilter;
import org.fream.features.savegamesynchro.entry.SaveConfigException;
import org.fream.gamemanagement.database.game.Game;
import org.fream.gamemanagement.database.game.GameServiceInterface;
import org.fream.gamemanagement.dto.OverrideGameDataForm;
import org.fream.mediamanagement.MediaCategory;
import org.fream.user.OwningGame;
import org.fream.user.OwningGameEntity;
import org.fream.user.OwningGameServiceInterface;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * REST endpoints of games, ownership, metadata and media
 */
@RestController
@Slf4j
@RequestMapping("/api/gm")
public class GameController {

    private final org.fream.permission.PermissionService permissions;

    private final GameServiceInterface gameService;
    private final GameAdminServiceInterface gameAdminService;
    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final OwningGameServiceInterface owningGameService;
    private final ApiProviderRegistryInterface apiProviderRegistry;

    public GameController(GameServiceInterface gameService,
                          GameAdminServiceInterface gameAdminService,
                          JwtAuthenticationFilter jwtAuthenticationFilter,
                          OwningGameServiceInterface owningGameService,
                          ApiProviderRegistryInterface apiProviderRegistry,
            org.fream.permission.PermissionService permissions) {
        this.permissions = permissions;
        this.gameService = gameService;
        this.gameAdminService = gameAdminService;
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.owningGameService = owningGameService;
        this.apiProviderRegistry = apiProviderRegistry;
    }

    @GetMapping("/providers")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_GAMES)
    public ResponseEntity<?> getProviders() {
        try {
            List<? extends AbstractGameApiProvider> providers = apiProviderRegistry.getProviders();
            String activeName = null;
            try {
                AbstractGameApiProvider active = apiProviderRegistry.getActiveGameProvider();
                if (active != null) activeName = active.getProviderName();
            } catch (Exception ignored) {}

            final String activeProviderName = activeName;
            List<Map<String, Object>> result = providers.stream()
                    .map(p -> Map.<String, Object>of(
                            "name", p.getProviderName(),
                            "active", p.getProviderName().equalsIgnoreCase(activeProviderName)
                    ))
                    .toList();
            return ResponseEntity.ok(result);
        } catch (Exception e) {
            log.error("Error fetching API providers", e);
            return ResponseEntity.status(500).body("Error fetching providers");
        }
    }

    /**
     * Games the user may see, without catalog right only the own ones
     * @param request: HttpServletRequest of the user
     * @return ResponseEntity map of game data
     */
    @GetMapping("/games")
    @PreAuthorize("isAuthenticated()")
    @Transactional
    public ResponseEntity<?> getAllGames(HttpServletRequest request) {
        UUID user = jwtAuthenticationFilter.getCurrentUserUUID(request);
        // Without "see the catalog" only the own games, the library needs their data
        java.util.Set<UUID> owned = org.fream.permission.CurrentUser.has(org.fream.permission.CorePermissions.STORE_VIEW)
                ? null
                : owningGameService.findByUserUUID(user).stream().map(OwningGame::getGameUUID).collect(java.util.stream.Collectors.toSet());
        return ResponseEntity.ok(gameAdminService.buildGameDataMaps(gameService.findAll().stream()
                .filter(g -> owned == null || owned.contains(g.getId()))
                .filter(g -> permissions.visible(user, g)).toList()));
    }

    /**
     * Data of one visible game
     * @param gameUUID: UUID of the game
     * @param request: HttpServletRequest of the user
     * @return ResponseEntity game data, 404 if not visible
     */
    @GetMapping("/game")
    @PreAuthorize("isAuthenticated()")
    @Transactional(readOnly = true)
    public ResponseEntity<?> getGameInformation(@RequestParam UUID gameUUID, HttpServletRequest request) {
        Optional<? extends Game> gameOpt = gameService.findById(gameUUID);

        if (gameOpt.isEmpty() || !permissions.visible(jwtAuthenticationFilter.getCurrentUserUUID(request), gameOpt.get())) {
            return ResponseEntity.status(404).body("Game not found!");
        } else {
            Game game = gameOpt.get();
            return ResponseEntity.ok(Map.of(game.getId().toString(), gameAdminService.buildGameDataMap(game)));
        }
    }

    /**
     * Owned game of a user
     * @param owningGameUUID: UUID of the ownership
     */
    private record UserOwningGame(UUID userUUID, UUID gameUUID, UUID owningGameUUID) {}

    /**
     * Games the user owns
     * @param request: HttpServletRequest of the user
     * @return ResponseEntity list of owned games
     */
    @GetMapping("/games/owned")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> getOwnedGames(HttpServletRequest request) {
        UUID userUUID = jwtAuthenticationFilter.getCurrentUserUUID(request);
        List<OwningGame> owningGames = owningGameService.findByUserUUID(userUUID);
        List<UserOwningGame> ret = new ArrayList<>();

        for (OwningGame owningGame : owningGames) {
            // Owned but now hidden, tag / library denied later: not shown
            if (gameService.findById(owningGame.getGameUUID()).filter(g -> permissions.visible(userUUID, g)).isPresent()) {
                ret.add(new UserOwningGame(userUUID, owningGame.getGameUUID(), owningGame.getId()));
            }
        }

        return ResponseEntity.ok(ret);
    }

    /**
     * Adds a visible game to the user library
     * @param request: HttpServletRequest of the user
     * @param gameUUID: UUID of the game
     * @return ResponseEntity owning game, 409 if owned already
     */
    @PostMapping("/game/buy")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.GAME_ACQUIRE)
    public ResponseEntity<?> buyGame(HttpServletRequest request, @RequestParam UUID gameUUID) {
        UUID currentUserUUID = jwtAuthenticationFilter.getCurrentUserUUID(request);
        List<OwningGame> alreadyOwningGames = owningGameService.findByUserUUID(currentUserUUID);

        for (OwningGame owningGame : alreadyOwningGames) {
            if (owningGame.getGameUUID().equals(gameUUID)) {
                return ResponseEntity.ok("User already owns this game");
            }
        }

        if (gameService.findById(gameUUID).filter(g -> permissions.visible(currentUserUUID, g)).isPresent()) {
            OwningGame newOwningGame = new OwningGameEntity();
            newOwningGame.setGameUUID(gameUUID);
            newOwningGame.setUserUUID(currentUserUUID);
            owningGameService.save(newOwningGame);
            return ResponseEntity.ok("Game added to User owned Games");
        }

        return ResponseEntity.status(404).body("Game not found");
    }

    /**
     * Overrides game data by hand
     * @param overrideGameData: OverrideGameDataForm new values
     * @return ResponseEntity ok, 400 on invalid save config
     */
    @PostMapping("/game/edit")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_GAMES)
    public ResponseEntity<?> editGame(@RequestBody OverrideGameDataForm overrideGameData) {
        boolean success;
        try {
            success = gameAdminService.editGame(overrideGameData);
        } catch (SaveConfigException e) {
            return ResponseEntity.badRequest().body(e.toBody());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "INVALID_GAME_DATA", "message", e.getMessage()));
        }
        if (success) {
            return ResponseEntity.ok("Game edited!");
        } else {
            return ResponseEntity.status(404).body("Game not found!");
        }
    }

    /**
     * Identifies a game with a provider game and loads its metadata
     * @param gameUUID: String id of the game
     * @param providerGameId: String id at the provider
     * @param igdbID: String old name of providerGameId
     * @param providerName: String provider, null for the main one
     * @return ResponseEntity ok, 400 without id
     */
    @PostMapping("/game/identify")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_GAMES)
    public ResponseEntity<?> updateGame(
            @RequestParam String gameUUID,
            @RequestParam(required = false) String providerGameId,
            @RequestParam(required = false) String igdbID,
            @RequestParam(required = false) String providerName) {
        try {
            String targetId = providerGameId != null ? providerGameId : igdbID;
            if (targetId == null || targetId.isBlank()) {
                return ResponseEntity.badRequest().body("Missing parameter: providerGameId or igdbID");
            }

            boolean success = gameAdminService.identifyAndSaveGame(UUID.fromString(gameUUID), providerName, targetId);
            if (success) {
                return ResponseEntity.ok("Game updated");
            } else {
                return gameNotFoundInDBError();
            }
        } catch (Exception e) {
            log.error("Error at identify/update Game {} ", gameUUID, e);
            return ResponseEntity.status(400).body("Error identifying game: " + e.getMessage());
        }
    }

    /**
     * Search result for the admin UI
     */
    record SearchResultGame(String name, int year, String cover_id, String coverUrl, String igdbID,
                            String providerName) { }

    /**
     * Searches games at a metadata provider
     * @param searchTerm: String query
     * @param providerName: String provider, null for the main one
     * @return ResponseEntity list of SearchResultGame
     */
    @GetMapping("/game/metadata/search")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_GAMES)
    public ResponseEntity<?> searchMetadata(
            @RequestParam String searchTerm,
            @RequestParam(required = false) String providerName) {
        try {
            AbstractGameApiProvider gameProvider = null;
            if (providerName != null && !providerName.isBlank()) {
                gameProvider = apiProviderRegistry.getProvider(providerName).orElse(null);
            }
            if (gameProvider == null) {
                gameProvider = apiProviderRegistry.getActiveGameProvider();
            }

            List<GameResultForm> searchResults = gameProvider.findGames(searchTerm, 0);

            final String resolvedProviderName = gameProvider.getProviderName();
            List<SearchResultGame> retSearchResults = searchResults.stream()
                    .map(fg -> {
                        String coverUrl = fg.coverID() != null && !fg.coverID().isBlank()
                                ? apiProviderRegistry.buildMediaUrl(resolvedProviderName, fg.coverID(),
                                MediaCategory.GAME_COVER)
                                : "";
                        return new SearchResultGame(
                                fg.name(),
                                fg.releaseYear(),
                                fg.coverID(),
                                coverUrl,
                                String.valueOf(fg.id()),
                                resolvedProviderName
                        );
                    })
                    .toList();

            return ResponseEntity.ok(retSearchResults);
        } catch (APIException e) {
            return ResponseEntity.status(400).body("API Error: " + e.getMessage());
        } catch (Exception e) {
            log.error("API Call Error on Searching for: {}", searchTerm, e);
            return ResponseEntity.status(404).body("API Call Error on Searching for: " + searchTerm);
        }
    }

    /**
     * Media a provider offers for a game
     * @param providerGameId: String id at the provider
     * @param providerName: String provider, null for the main one
     * @return ResponseEntity AvailableMediaForm
     */
    @GetMapping("/game/media/available")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_GAMES)
    public ResponseEntity<?> getAvailableMedia(
            @RequestParam String providerGameId,
            @RequestParam(required = false) String providerName) throws APIException {
        GameAdminServiceInterface.AvailableMediaForm mediaForm = gameAdminService
                .fetchAvailableMediaFromProvider(providerName, providerGameId);
        return ResponseEntity.ok(mediaForm);
    }

    /**
     * Full URL of a provider media
     * @param mediaIdentifier: String id at the provider
     * @param category: MediaCategory kind
     * @param providerName: String provider, null for the main one
     * @return ResponseEntity URL
     */
    @GetMapping("/game/media/url")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_GAMES)
    public ResponseEntity<?> getMediaUrl(
            @RequestParam String mediaIdentifier,
            @RequestParam MediaCategory category,
            @RequestParam(required = false) String providerName) {
        String url = gameAdminService.buildMediaUrl(providerName, mediaIdentifier, category);
        return ResponseEntity.ok(Map.of("url", url != null ? url : ""));
    }

    /**
     * Downloads a provider media into a game
     * @param gameUUID: String id of the game
     * @param mediaIdentifier: String id at the provider
     * @param category: MediaCategory kind
     * @param providerName: String provider, null for the main one
     * @return ResponseEntity ok or 400
     */
    @PostMapping("/game/media/add")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_GAMES)
    public ResponseEntity<?> addMediaToGame(@RequestParam String gameUUID,
                                            @RequestParam String mediaIdentifier,
                                            @RequestParam MediaCategory category,
                                            @RequestParam(required = false) String providerName) {
        boolean success = gameAdminService.addMediaToGame(UUID.fromString(gameUUID), mediaIdentifier, category, providerName);
        if (success) {
            return ResponseEntity.ok("Media added to game successfully.");
        } else {
            return ResponseEntity.status(400).body("Failed to add media to game.");
        }
    }

    /**
     * Removes a media from a game
     * @param gameUUID: String id of the game
     * @param mediaUUID: String id of the media
     * @param category: MediaCategory kind
     * @return ResponseEntity ok or 400
     */
    @PostMapping("/game/media/remove")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_GAMES)
    public ResponseEntity<?> removeMediaFromGame(@RequestParam String gameUUID,
                                                 @RequestParam String mediaUUID,
                                                 @RequestParam MediaCategory category) {
        boolean success = gameAdminService.removeMediaFromGame(UUID.fromString(gameUUID), UUID.fromString(mediaUUID), category);
        if (success) {
            return ResponseEntity.ok("Media removed from game successfully.");
        } else {
            return ResponseEntity.status(400).body("Failed to remove media from game.");
        }
    }

    /**
     * Marks a game as ignored
     * @param gameUUID: String id of the game
     * @return ResponseEntity ok or 404
     */
    @PostMapping("/game/ignore")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_GAMES)
    public ResponseEntity<?> ignoreGame(@RequestParam String gameUUID) {
        boolean success = gameAdminService.ignoreGame(UUID.fromString(gameUUID));
        if (success) {
            return ResponseEntity.ok("Game ignored");
        } else {
            return gameNotFoundInDBError();
        }
    }

    /**
     * Links an executor to a game
     * @param gameExecutorUUID: String id of the executor
     * @param gameUUID: String id of the game
     * @return ResponseEntity ok or 404
     */
    @PostMapping("/game/executor/add")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_GAMES)
    public ResponseEntity<?> addExecutorToGame(@RequestParam String gameExecutorUUID, @RequestParam String gameUUID) {
        boolean success = gameAdminService.addExecutorToGame(UUID.fromString(gameExecutorUUID), UUID.fromString(gameUUID));
        if (success) {
            return ResponseEntity.ok("Game Executor added to Game!");
        } else {
            return ResponseEntity.status(404).body("Game Executor or Game not found!");
        }
    }

    /**
     * Unlinks an executor from a game
     * @param gameExecutorUUID: String id of the executor
     * @param gameUUID: String id of the game
     * @return ResponseEntity ok or 404
     */
    @PostMapping("/game/executor/remove")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_GAMES)
    public ResponseEntity<?> removeExecutorToGame(@RequestParam String gameExecutorUUID, @RequestParam String gameUUID) {
        boolean success = gameAdminService.removeExecutorFromGame(UUID.fromString(gameExecutorUUID), UUID.fromString(gameUUID));
        if (success) {
            return ResponseEntity.ok("Game Executor removed from Game!");
        } else {
            return ResponseEntity.status(404).body("Game Executor or Game not found!");
        }
    }

    /**
     * Helper Method: 404 for an unknown game
     * @return ResponseEntity 404
     */
    private ResponseEntity<?> gameNotFoundInDBError() {
        log.error("Game UUID in DB not found!");
        return ResponseEntity.status(404).body("Game UUID in DB not found!");
    }

    @GetMapping("/executors")
    @PreAuthorize("isAuthenticated()")
    @Transactional(readOnly = true)
    public ResponseEntity<?> getAllExecutors() {
        return ResponseEntity.ok(gameAdminService.buildAllExecutorsMap());
    }
}