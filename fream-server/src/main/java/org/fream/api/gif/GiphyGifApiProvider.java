package org.fream.api.gif;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.fream.api.APIException;
import org.fream.api.HttpJson;
import org.fream.api.dto.GifResultForm;
import org.fream.settings.SettingCategory;
import org.fream.settings.SettingDefinition;
import org.fream.settings.SettingUpdatedEvent;
import org.fream.settings.SettingsServiceInterface;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Gif API for Giphy
 */
@Service
@Slf4j
public class GiphyGifApiProvider extends AbstractGifApiProvider {

    private String apiKey;

    private final ObjectMapper objectMapper;

    public GiphyGifApiProvider(SettingsServiceInterface settingsService, ObjectMapper objectMapper) {
        super(settingsService);
        this.objectMapper = objectMapper;
    }

    @Override
    public String getProviderName() {
        return "GIPHY";
    }

    /**
     * Registers Giphy specific settings alongside the default-enabled toggle
     */
    @Override
    public List<SettingDefinition> getInitialSettings() {
        List<SettingDefinition> settings = new ArrayList<>(super.getInitialSettings());
        settings.add(SettingDefinition.secret("Giphy API Key", "giphy_api_key", SettingCategory.API, "<PUT_YOUR_GIPHY_API_KEY_HERE>"));
        return settings;
    }

    /**
     * Initialize the Giphy API
     */
    @Override
    @PostConstruct
    public void initialize() {
        if (!isEnabled()) {
            log.info("[GIPHY API] Provider is disabled in settings.");
            this.apiKey = null;
            return;
        }

        this.apiKey = settingsService.getSettingValueByKeyOr("giphy_api_key", "").trim();

        if (apiKey.isEmpty() || apiKey.contains("<PUT_YOUR")) {
            log.warn("[GIPHY API] API Key is missing or default.");
            this.apiKey = null;
        } else {
            log.info("[GIPHY API] Provider initialized successfully.");
        }
    }

    /**
     * Listens for setting updates and re-initializes provider dynamically
     */
    @EventListener
    public void onSettingUpdated(SettingUpdatedEvent event) {
        if (event.key().equals("giphy_api_key") || event.key().equals(getEnabledSettingKey())) {
            log.info("[GIPHY API] Settings updated, re-initializing...");
            initialize();
        }
    }

    @Override
    public boolean isInitialized() {
        return isEnabled() && apiKey != null && !apiKey.isEmpty();
    }

    /**
     * Search for Gifs at Giphy
     * @param query: Query String for searching
     * @param limit: Limit the Results to a maximum Number
     * @return List of GifResults: List of founded Gifs
     * @throws APIException: Throws APIException if something went wrong
     */
    @Override
    public List<GifResultForm> searchGifs(String query, int limit) throws APIException {

        // Check if API is initialized
        if (!isInitialized()) {
            throw new APIException(getProviderName(), "Provider is disabled or API Key is not configured.");
        }

        // Encode Query in UTF8
        String encodedQuery = URLEncoder.encode(query, StandardCharsets.UTF_8);

        // Create Request URL
        String url = String.format("https://api.giphy.com/v1/gifs/search?api_key=%s&q=%s&limit=%d&rating=r",
                apiKey, encodedQuery, limit);

        // Execute Result and return it
        return executeRequest(url);
    }

    /**
     * Gets actual trending Gifs on Giphy
     * @param limit: limit the Results to a maximum Number
     * @return List of GifResult: Lists all founded GIFs as GifResult
     * @throws APIException: Throws APIException if something went wrong
     */
    @Override
    public List<GifResultForm> getTrendingGifs(int limit) throws APIException {

        // Check if API is initialized
        if (!isInitialized()) {
            throw new APIException(getProviderName(), "Provider is disabled or API Key is not configured.");
        }

        // Create Request URL
        String url = String.format("https://api.giphy.com/v1/gifs/trending?api_key=%s&limit=%d&rating=r",
                apiKey, limit);

        // Execute Request and return it
        return executeRequest(url);
    }

    /**
     * Helper-Function for executing API Request on Giphy
     * @param url: Giphy API Call URL
     * @return List of Gif Result: Gif Results of the Request
     * @throws APIException: Throws APIException if something went wrong
     */
    private List<GifResultForm> executeRequest(String url) throws APIException {
        try {
            // Execute Http Request
            JsonNode root = HttpJson.get(getProviderName(), url, objectMapper, httpClient);
            // Get result data from Request
            JsonNode dataArray = root.path("data");

            // Analyze results
            List<GifResultForm> results = new ArrayList<>();
            for (JsonNode item : dataArray) {
                // GIF ID
                String id = item.path("id").asText();
                // GIF Title
                String title = item.path("title").asText();

                // Look for images and get original and preview URL
                JsonNode images = item.path("images");
                String originalUrl = images.path("original").path("url").asText();
                String previewUrl = images.path("fixed_height_small").path("url").asText();
                // Analyze Original Image for Height and Width
                int width = images.path("original").path("width").asInt();
                int height = images.path("original").path("height").asInt();

                // Check if original is present amd create Gif Result Object
                if (!originalUrl.isEmpty()) {
                    results.add(new GifResultForm(id, title, originalUrl, previewUrl.isEmpty() ? originalUrl : previewUrl, width, height));
                }
            }

            // Return founded GIFs
            return results;
        } catch (Exception e) {
            log.error("[GIPHY API] Failed to execute API call", e);
            throw new APIException(getProviderName(), e.getMessage());
        }
    }
}