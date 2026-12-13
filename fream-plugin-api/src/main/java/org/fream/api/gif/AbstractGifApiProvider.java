package org.fream.api.gif;

import org.fream.api.APIException;
import org.fream.api.ApiDomain;
import org.fream.api.ExternalApiProvider;
import org.fream.api.dto.GifResultForm;
import org.fream.settings.SettingsServiceInterface;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;

/**
 * Abstract GIF Api Provider Class
 * Each Gif API Provider needs to provide these functionalities
 */
public abstract class AbstractGifApiProvider implements ExternalApiProvider {

    protected final SettingsServiceInterface settingsService;
    protected final HttpClient httpClient;

    /**
     * Constructor injecting the SettingsService and setting up HTTP Client
     * @param settingsService SettingsService instance
     */
    public AbstractGifApiProvider(SettingsServiceInterface settingsService) {
        this.settingsService = settingsService;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    /**
     * Returns the Type of the external API System
     * @return ApiDomain: Type of external API Provider
     */
    @Override
    public ApiDomain getDomain() {
        return ApiDomain.GIF;
    }

    /**
     * Checks if this API provider is enabled in the settings
     * @return boolean: true if enabled, false otherwise
     */
    @Override
    public boolean isEnabled() {
        return settingsService.getBooleanSetting(getEnabledSettingKey(), true);
    }

    /**
     * Search for Gifs by a specific search Query
     * @param query: Query String for searching
     * @param limit: Limit the Results to a maximum Number
     * @return List of GifResult: Lists all founded GIFs as GifResult
     * @throws APIException: Throws APIException if something went wrong
     */
    public abstract List<GifResultForm> searchGifs(String query, int limit) throws APIException;

    /**
     * Gets actual trending Gifs
     * @param limit: limit the Results to a maximum Number
     * @return List of GifResult: Lists all founded GIFs as GifResult
     * @throws APIException: Throws APIException if something went wrong
     */
    public abstract List<GifResultForm> getTrendingGifs(int limit) throws APIException;
}