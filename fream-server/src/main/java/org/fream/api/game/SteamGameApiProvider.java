package org.fream.api.game;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.fream.api.APIException;
import org.fream.api.HttpJson;
import org.fream.api.dto.GameResultForm;
import org.fream.mediamanagement.MediaCategory;
import org.fream.settings.SettingCategory;
import org.fream.settings.SettingDefinition;
import org.fream.settings.SettingUpdatedEvent;
import org.fream.settings.SettingsServiceInterface;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Game API Provider for Steam using the official Steam Storefront API
 */
@Service
@Slf4j
public class SteamGameApiProvider extends AbstractGameApiProvider {

    private static final Pattern YEAR = Pattern.compile("(\\d{4})");

    private static final Set<GameApiCapability> CAPABILITIES = EnumSet.of(
            GameApiCapability.IDENTIFIER,
            GameApiCapability.TITLE,
            GameApiCapability.DESCRIPTION,
            GameApiCapability.RELEASE_YEAR,
            GameApiCapability.GAME_COVER,
            GameApiCapability.GAME_BANNER,
            GameApiCapability.GAME_SCREENSHOT,
            GameApiCapability.GAME_TRAILER
    );

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private boolean initialized = false;

    public SteamGameApiProvider(SettingsServiceInterface settingsService, ObjectMapper objectMapper) {
        super(settingsService);
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    @Override
    public String getProviderName() {
        return "STEAM";
    }

    @Override
    public Set<GameApiCapability> getCapabilities() {
        return CAPABILITIES;
    }

    /**
     * Registers Steam specific settings alongside the default enabled toggle
     */
    @Override
    public List<SettingDefinition> getInitialSettings() {
        List<SettingDefinition> settings = new ArrayList<>(super.getInitialSettings());
        settings.add(SettingDefinition.secret("Steam Web API Key (Optional)", "steam_api_key", SettingCategory.API, ""));
        return settings;
    }

    /**
     * Initialize the Steam API Provider
     */
    @Override
    @PostConstruct
    public void initialize() {
        if (!isEnabled()) {
            log.info("[STEAM API] Provider is disabled in settings.");
            this.initialized = false;
            return;
        }

        this.initialized = true;
        log.info("[STEAM API] Provider initialized successfully.");
    }

    /**
     * Listens for setting updates and re-initializes provider dynamically
     */
    @EventListener
    public void onSettingUpdated(SettingUpdatedEvent event) {
        if (event.key().equals(getEnabledSettingKey()) || event.key().equals("steam_api_key")) {
            log.info("[STEAM API] Settings updated, re-initializing...");
            initialize();
        }
    }

    @Override
    public boolean isInitialized() {
        return isEnabled() && initialized;
    }

    /**
     * Search for Games by name in the Steam store
     * @param name: String search query
     * @param limit: int maximum number of results
     * @return List of GameResultForm with confidence
     * @throws APIException not initialized or request failed
     */
    @Override
    public List<GameResultForm> findGames(String name, int limit) throws APIException {

        // Check if initialized
        if (!isInitialized()) {
            throw new APIException(getProviderName(), "Provider is disabled or not initialized.");
        }

        try {
            // Encode Name as UTF8 and create request URL String
            String encodedName = URLEncoder.encode(name, StandardCharsets.UTF_8);
            String url = String.format("https://store.steampowered.com/api/storesearch/?term=%s&l=german&cc=DE", encodedName);

            // Execute Request
            JsonNode root = HttpJson.get(getProviderName(), url, objectMapper, httpClient);
            // Get Items from Request
            JsonNode items = root.path("items");

            // Analyze founded Games
            List<GameResultForm> results = new ArrayList<>();
            int count = 0;
            for (JsonNode item : items) {
                // Check limit 0 -> no Limit
                if (limit > 0 && count >= limit) break;

                // Get ID and Title of the Game
                String appId = item.path("id").asText();
                String title = item.path("name").asText();

                // Calculate Confidence from searched Game Title and founded Title
                int confidence = TitleSimilarity.percent(title, name);

                // Steam Header Image -> Cover
                String coverUrl = item.path("tiny_image").asText();

                // Create found Result Object and save it
                results.add(new GameResultForm(title, Long.parseLong(appId), coverUrl, 0, confidence));
                count++;
            }

            // Return list of founded Games
            return results;
        } catch (Exception e) {
            log.error("[STEAM API] Failed to search games for query: {}", name, e);
            throw new APIException(getProviderName(), e.getMessage());
        }
    }

    /**
     * Details of a Steam app
     * @param providerGameId: String Steam AppID
     * @return ProviderGame with header image, screenshots and trailers
     * @throws APIException not initialized or request failed
     */
    @Override
    public ProviderGame getGameDetailsById(String providerGameId) throws APIException {

        // Check if Initialized
        if (!isInitialized()) {
            throw new APIException(getProviderName(), "Provider is disabled or not initialized.");
        }

        try {
            // Create Request URL
            String url = String.format("https://store.steampowered.com/api/appdetails?appids=%s&l=german", providerGameId);

            // Send Request
            JsonNode root = HttpJson.get(getProviderName(), url, objectMapper, httpClient);
            JsonNode appData = root.path(providerGameId);

            // Check if something found
            if (!appData.path("success").asBoolean()) {
                throw new APIException(getProviderName(), "No game details found for AppID: " + providerGameId);
            }

            // Get Data from Request Object
            JsonNode data = appData.path("data");

            // release year, Steam gives a localized date text like 14. Nov. 2023
            int releaseYear = 0;
            String releaseDateStr = data.path("release_date").path("date").asText("");
            Matcher yearMatcher = YEAR.matcher(releaseDateStr);
            if (yearMatcher.find()) {
                releaseYear = Integer.parseInt(yearMatcher.group(1));
            }

            // Cover -> Header Image
            String headerImage = data.path("header_image").asText("");

            List<String> screenshots = new ArrayList<>();
            for (JsonNode ss : data.path("screenshots")) {
                screenshots.add(ss.path("path_full").asText());
            }

            List<String> trailers = new ArrayList<>();
            for (JsonNode movie : data.path("movies")) {
                trailers.add(movie.path("mp4").path("max").asText());
            }

            return new ProviderGameData(
                    getProviderName(),
                    providerGameId,
                    data.path("name").asText(""),
                    data.path("short_description").asText(""),
                    releaseYear,
                    Optional.empty(),
                    Optional.of(headerImage),
                    List.of(),
                    List.of(),
                    screenshots,
                    trailers,
                    Set.of()
            );

        } catch (Exception e) {
            log.error("[STEAM API] Failed to fetch details for AppID: {}", providerGameId, e);
            throw new APIException(getProviderName(), e.getMessage());
        }
    }

    /**
     * Builds full downloadable/streamable URL for Steam media
     */
    @Override
    public String buildMediaUrl(String mediaIdentifier, MediaCategory category) {
        // Check if Media Identifier is present
        if (mediaIdentifier == null || mediaIdentifier.isBlank()) return null;

        // Check if Media Identifier is already a URL
        if (mediaIdentifier.startsWith("http://") || mediaIdentifier.startsWith("https://")) {
            return mediaIdentifier;
        }

        // Create Media URL
        return switch (category.name()) {
            case "GAME_BANNER" -> "https://cdn.akamai.steamstatic.com/steam/apps/" + mediaIdentifier + "/page_bg_generated_v6.jpg";
            case "GAME_LOGO" -> "https://cdn.akamai.steamstatic.com/steam/apps/" + mediaIdentifier + "/logo.png";
            // Default / Cover
            default -> "https://cdn.akamai.steamstatic.com/steam/apps/" + mediaIdentifier + "/header.jpg";
        };
    }
}
