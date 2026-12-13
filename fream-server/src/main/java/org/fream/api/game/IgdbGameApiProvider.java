package org.fream.api.game;

import com.api.igdb.apicalypse.APICalypse;
import com.api.igdb.exceptions.RequestException;
import com.api.igdb.request.IGDBWrapper;
import com.api.igdb.request.ProtoRequestKt;
import com.api.igdb.request.TwitchAuthenticator;
import com.api.igdb.utils.TwitchToken;
import com.google.protobuf.Timestamp;
import org.fream.api.APIException;
import org.fream.api.dto.GameResultForm;
import org.fream.mediamanagement.MediaCategory;
import org.fream.settings.Setting;
import org.fream.settings.SettingCategory;
import org.fream.settings.SettingDefinition;
import org.fream.settings.SettingsServiceInterface;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import proto.*;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Game API Provider for the Internet Game Database IGDB
 */
@Service
@Slf4j
public class IgdbGameApiProvider extends AbstractGameApiProvider {

    /**
     * Capabilities of the IGDB API
     */
    private static final Set<GameApiCapability> CAPABILITIES = EnumSet.of(
            GameApiCapability.IDENTIFIER,
            GameApiCapability.TITLE,
            GameApiCapability.DESCRIPTION,
            GameApiCapability.RELEASE_YEAR,
            GameApiCapability.RATING,
            GameApiCapability.GAME_COVER,
            GameApiCapability.GAME_LOGO,
            GameApiCapability.GAME_BANNER,
            GameApiCapability.GAME_SCREENSHOT,
            GameApiCapability.GAME_TRAILER
    );

    private IGDBWrapper igdbWrapper;

    public IgdbGameApiProvider(SettingsServiceInterface settingsService) {
        super(settingsService);
    }

    @Override
    public String getProviderName() {
        return "IGDB";
    }

    @Override
    public Set<GameApiCapability> getCapabilities() {
        return CAPABILITIES;
    }

    @Override
    public List<SettingDefinition> getInitialSettings() {
        List<SettingDefinition> settings = new ArrayList<>(super.getInitialSettings());
        settings.add(new SettingDefinition("IGDB Client ID", "igdb_client_id", SettingCategory.API, "<PUT_YOUR_IGDB_CLIENT_ID_HERE>"));
        settings.add(SettingDefinition.secret("IGDB Secret", "igdb_secret", SettingCategory.API, "<PUT_YOUR_IGDB_SECRET_HERE>"));
        return settings;
    }

    @Override
    public boolean isInitialized() {
        return igdbWrapper != null;
    }

    /**
     * Initializing Method for IGDB
     */
    @Override
    @PostConstruct
    public void initialize() {
        Optional<Setting> optionalClient_id = settingsService.findByKey("igdb_client_id");
        Optional<Setting> optionalClient_secret = settingsService.findByKey("igdb_secret");

        // Check if IGDB API Settings are Present
        if (optionalClient_id.isPresent() && optionalClient_secret.isPresent()
                && !optionalClient_id.get().getValue().equals("<PUT_YOUR_IGDB_CLIENT_ID_HERE>")
                && !optionalClient_secret.get().getValue().equals("<PUT_YOUR_IGDB_SECRET_HERE>")) {
            String clientId = optionalClient_id.get().getValue().trim();
            String clientSecret = optionalClient_secret.get().getValue().trim();
            // Generate new IGDB API Token
            generateNewToken(clientId, clientSecret);
        } else {
            log.warn("[IGDB API] Credentials not yet configured or incomplete.");
        }
    }

    /**
     * Helper Method for generating new IGDB API Token
     * @param clientId: IGDB API Client ID
     * @param clientSecret: IGDB Client Secret
     */
    private void generateNewToken(String clientId, String clientSecret) {
        try {
            TwitchAuthenticator tAuth = TwitchAuthenticator.INSTANCE;
            // Request new Twitch Token via Twitch Authenticator and ClientID and ClientSecret
            TwitchToken twitchToken = tAuth.requestTwitchToken(clientId, clientSecret);
            if (twitchToken != null) {
                // Setup IGDB Wrapper
                this.igdbWrapper = IGDBWrapper.INSTANCE;
                this.igdbWrapper.setCredentials(clientId, twitchToken.getAccess_token());
                log.info("[IGDB API] Successfully initialized IGDB Wrapper.");
            } else {
                log.error("[IGDB API] Twitch Token generation failed.");
            }
        } catch (Exception e) {
            log.error("[IGDB API] Failed to initialize Twitch Token: {}", e.getMessage());
        }
    }

    /**
     * Search for Games by name at IGDB
     * @param name: String search query
     * @param limit: int maximum number of results
     * @return List of GameResultForm with confidence
     * @throws APIException not initialized or request failed
     */
    @Override
    public List<GameResultForm> findGames(String name, int limit) throws APIException {

        // Check init State
        if (!isInitialized()) {
            throw new APIException(getProviderName(), "Wrapper is not initialized.");
        }

        try {
            log.info("[IGDB API] Searching games for query: {}", name);

            // Create Request Object
            // Search for ID, Name, First Releasee Date and Cover
            APICalypse apiCalypse = new APICalypse()
                    .fields("id, name, first_release_date, cover.image_id")
                    .search(name);

            // Limit of Zero -> Infinity
            if (limit > 0) {
                // Set API Calypse Limit
                apiCalypse.limit(limit);
            }

            // Send Request and Save Results to List
            List<Game> games = ProtoRequestKt.games(igdbWrapper, apiCalypse);

            // Analyze founded Games
            List<GameResultForm> foundGames = new ArrayList<>();
            for (Game game : games) {
                String foundName = game.getName();
                long id = game.getId();

                // Calculate Confidence with the searched String
                int confidence = TitleSimilarity.percent(foundName, name);

                // Get Cover ID
                // Empty String Fallback
                String coverID = game.hasCover() ? game.getCover().getImageId() : "";

                // Get Release Year from Release Date
                int releaseYear = getYearFromTimestamp(game.getFirstReleaseDate());

                foundGames.add(new GameResultForm(foundName, id, coverID, releaseYear, confidence));
            }

            // Return analyzed found Games
            return foundGames;
        } catch (RequestException e) {
            throw new APIException(getProviderName(), "Request failed: " + e.getMessage());
        }
    }

    /**
     * All information IGDB has about a game
     * @param providerGameId: String IGDB game id
     * @return ProviderGame with media identifiers
     * @throws APIException not initialized or request failed
     */
    @Override
    public ProviderGame getGameDetailsById(String providerGameId) throws APIException {

        // Check init State
        if (!isInitialized()) {
            throw new APIException(getProviderName(), "Wrapper is not initialized.");
        }

        try {
            // Parse ID
            long numericId = Long.parseLong(providerGameId);

            // Create Request Object
            // Search for ID, Name, Description, Rating, Cover, Genres, Artworks,
            // Screenshots, Age Rating, Videos, Release Date
            APICalypse apiCalypse = new APICalypse()
                    .fields("id, name, summary, total_rating, total_rating_count, " +
                            "cover.image_id, genres.name, artworks.image_id, " +
                            "screenshots.image_id, age_ratings.rating_cover_url, " +
                            "videos.video_id, first_release_date")
                    .where("id = " + numericId);

            // Send Request
            List<Game> games = ProtoRequestKt.games(igdbWrapper, apiCalypse);

            // Check if something found and return the first Result
            if (!games.isEmpty()) {
                return toProviderGame(games.getFirst());
            }

            throw new APIException(getProviderName(), "No game details found for ID: " + providerGameId);
        } catch (NumberFormatException e) {
            throw new APIException(getProviderName(), "Invalid ID format for IGDB (expected number): " + providerGameId);
        } catch (RequestException e) {
            throw new APIException(getProviderName(), "Request failed: " + e.getMessage());
        }
    }

    /**
     * Full IGDB image or YouTube URL of a media identifier
     * @param mediaIdentifier: String image id, video id or full link
     * @param category: MediaCategory decides the image size
     * @return String URL, null without identifier
     */
    @Override
    public String buildMediaUrl(String mediaIdentifier, MediaCategory category) {

        // Check if MediaIdentifier is present
        if (mediaIdentifier == null || mediaIdentifier.isBlank()) {
            return null;
        }

        // Check if MediaIdentifier is already a Link
        if (mediaIdentifier.startsWith("http://") || mediaIdentifier.startsWith("https://")) {
            return mediaIdentifier;
        } else if (mediaIdentifier.startsWith("//")) {
            return "https:" + mediaIdentifier;
        }

        // Create IGDB Links
        return switch (category.name()) {
            case "GAME_COVER" -> "https://images.igdb.com/igdb/image/upload/t_cover_big/" + mediaIdentifier + ".webp";
            case "GAME_LOGO" -> "https://images.igdb.com/igdb/image/upload/t_logo_med/" + mediaIdentifier + ".webp";
            case "GAME_TRAILER" -> "https://www.youtube.com/watch?v=" + mediaIdentifier;
            default -> "https://images.igdb.com/igdb/image/upload/t_1080p/" + mediaIdentifier + ".webp";
        };
    }

    /**
     * IGDB game as ProviderGame, artworks offered as logos too since IGDB has no logos
     * @param game: Game of the IGDB protobuf API
     * @return ProviderGame
     */
    ProviderGame toProviderGame(Game game) {
        Double rating = game.getTotalRating() > 0 ? Double.valueOf(game.getTotalRating())
                : (game.getRating() > 0 ? game.getRating() : null);
        List<String> artworks = game.getArtworksList().stream().map(Artwork::getImageId).toList();
        return new ProviderGameData(
                getProviderName(),
                String.valueOf(game.getId()),
                game.getName(),
                game.getSummary(),
                game.hasFirstReleaseDate() ? getYearFromTimestamp(game.getFirstReleaseDate()) : 0,
                Optional.ofNullable(rating),
                game.hasCover() ? Optional.of(game.getCover().getImageId()) : Optional.empty(),
                artworks,
                artworks,
                game.getScreenshotsList().stream().map(Screenshot::getImageId).toList(),
                game.getVideosList().stream().map(GameVideo::getVideoId).toList(),
                game.getGenresList().stream().map(Genre::getName).collect(Collectors.toSet())
        );
    }

    /**
     * Helper Function to get Year as Integer from Timestamp
     * @param timestamp: timestamp to get the year from
     * @return Year as Integer
     */
    private static int getYearFromTimestamp(Timestamp timestamp) {

        // Check if timestamp is present
        if (timestamp == null) return 0;

        // Get Unix Seconds from Timestamp
        long unixSeconds = timestamp.getSeconds();

        // Calculate Java Date from Unix Seconds
        java.util.Date date = new java.util.Date(unixSeconds * 1000L);
        // Get Util Calendar Instance and set time to unix seconds date
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.setTime(date);

        // Get Year from Cal Object and returns it
        return cal.get(java.util.Calendar.YEAR);
    }
}