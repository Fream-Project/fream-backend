package org.fream.api.game;

import org.fream.api.APIException;
import org.fream.api.ApiDomain;
import org.fream.api.ExternalApiProvider;
import org.fream.api.dto.GameResultForm;
import org.fream.mediamanagement.MediaCategory;
import org.fream.settings.SettingsServiceInterface;

import java.util.List;
import java.util.Set;

/**
 * Abstract Game Api Provider Class
 * Each Game API Provider needs to provide these functionalities
 */
public abstract class AbstractGameApiProvider implements ExternalApiProvider {

    protected final SettingsServiceInterface settingsService;

    /**
     * Constructor injecting the SettingsService for managing dynamic API states
     * @param settingsService SettingsService instance
     */
    protected AbstractGameApiProvider(SettingsServiceInterface settingsService) {
        this.settingsService = settingsService;
    }

    /**
     * Returns the Type of the external API System
     * @return ApiDomain: Type of external API Provider
     */
    @Override
    public ApiDomain getDomain() {
        return ApiDomain.GAME;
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
     * Returns the set of capabilities supported by this API provider
     * @return Set of GameApiCapability
     */
    public abstract Set<GameApiCapability> getCapabilities();

    /**
     * Checks if this provider supports a specific capability
     * @param capability The capability to check
     * @return boolean
     */
    public boolean supportsCapability(GameApiCapability capability) {
        return getCapabilities().contains(capability);
    }

    /**
     * Search for Games by a specific search Query
     * @param name: Query String for searching
     * @param limit: Limit the Results to a maximum Number
     * @return List of GameResultForm: Lists all found Games as GameResult
     * @throws APIException: Throws APIException if something went wrong
     */
    public abstract List<GameResultForm> findGames(String name, int limit) throws APIException;

    /**
     * Get specific Information about a Game by its provider ID
     * @param providerGameId: Game Id at the Provider
     * @return ProviderGame: all information the provider has about the game, media as provider identifiers
     * @throws APIException: Throws APIException if something went wrong
     */
    public abstract ProviderGame getGameDetailsById(String providerGameId) throws APIException;

    /**
     * Builds the full download or stream URL for a given media identifier and category
     * @param mediaIdentifier: Image ID, Video ID or relative path from provider
     * @param category: MediaCategory e.g. GAME_COVER or GAME_TRAILER
     * @return String: Full downloadable/streamable URL
     */
    public abstract String buildMediaUrl(String mediaIdentifier, MediaCategory category);
}
