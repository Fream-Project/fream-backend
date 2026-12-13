package org.fream.api;

import org.fream.api.game.AbstractGameApiProvider;
import org.fream.api.gif.AbstractGifApiProvider;
import org.fream.mediamanagement.MediaCategory;
import org.fream.settings.SettingCategory;
import org.fream.settings.SettingUpdatedEvent;
import org.fream.settings.SettingsServiceInterface;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Finds the API providers and initializes them
 */
@Service
@Slf4j
public class ApiProviderRegistry implements ApiProviderRegistryInterface {

    private final Map<String, ExternalApiProvider> providers;
    private final SettingsServiceInterface settingsService;

    public ApiProviderRegistry(List<ExternalApiProvider> providerList, SettingsServiceInterface settingsService) {
        this.providers = providerList.stream()
                .collect(Collectors.toMap(
                        p -> p.getProviderName().toUpperCase(),
                        Function.identity()
                ));
        log.info("[ApiProviderRegistry] Registered {} API providers: {}", providers.size(), providers.keySet());
        this.settingsService = settingsService;
    }

    /**
     * Retrieves a provider by name, regardless of its active/initialized status
     * @param name: String The name of the provider
     * @param clazz: Class<T> ExternalApiProvider Class
     * @return Optional containing the provider if present
     */
    @Override
    @SuppressWarnings("unchecked")
    public <T extends ExternalApiProvider> Optional<T> getProvider(String name, Class<T> clazz) {

        // Check if name is present
        if (name == null || name.isBlank()) {
            return Optional.empty();
        }

        // Get Provider from Providers Map
        ExternalApiProvider provider = providers.get(name.toUpperCase());

        // Check if it's the right Class/Instance
        if (clazz.isInstance(provider)) {
            // Return Optional Object and Cast it
            return Optional.of((T) provider);
        }
        return Optional.empty();
    }

    /**
     * Get the Provider as Abstract Game Api Provider Optional Object by Provider Name
     * @param name: Name of the Provider
     * @return fetch a Game API provider by name
     */
    @Override
    public Optional<AbstractGameApiProvider> getProvider(String name) {
        return getProvider(name, AbstractGameApiProvider.class);
    }

    /**
     * Get Game Providers List
     * @return all registered Abstract Game API providers
     */
    @Override
    public List<AbstractGameApiProvider> getProviders() {
        return providers.values().stream()
                .filter(p -> p instanceof AbstractGameApiProvider)
                .map(p -> (AbstractGameApiProvider) p)
                .collect(Collectors.toList());
    }

    /**
     * Get GIF Providers List
     * @return all active GIF API providers
     */
    @Override
    public List<AbstractGifApiProvider> getActiveGifProviders() {
        return providers.values().stream()
                .filter(p -> p instanceof AbstractGifApiProvider && p.isInitialized())
                .map(p -> (AbstractGifApiProvider) p)
                .collect(Collectors.toList());
    }

    /**
     * Get the active main Game API Provider
     * @return active Game API provider
     */
    @Override
    public AbstractGameApiProvider getActiveGameProvider() throws APIException {
        // Get Main Provider from Settings
        // Fallback: IGDB
        String mainProvider = settingsService.getSettingValueByKeyOr("main_game_api_provider", "IGDB");
        return getProvider(mainProvider, AbstractGameApiProvider.class)
                .filter(ExternalApiProvider::isInitialized)
                .orElseThrow(() -> new APIException("Game-System", mainProvider + " not initialized."));
    }

    /**
     * Builds a full media URL using the specified provider name
     * Fallback: use the active provider if the name is empty or not found
     * @return Media URL String
     */
    @Override
    public String buildMediaUrl(String providerName, String mediaIdentifier, MediaCategory category) {

        // Check if Media Identifier is present
        if (mediaIdentifier == null || mediaIdentifier.isBlank()) {
            return null;
        }

        // Check if Media Identifier is already a Link
        if (mediaIdentifier.startsWith("http://") || mediaIdentifier.startsWith("https://") || mediaIdentifier.startsWith("//")) {
            return mediaIdentifier;
        }

        // Get Provider by Name
        AbstractGameApiProvider provider = null;
        if (providerName != null && !providerName.isBlank()) {
            provider = getProvider(providerName, AbstractGameApiProvider.class).orElse(null);
        }

        // Check if provider is present
        if (provider == null) {
            log.warn("[ApiProviderRegistry] Could not resolve active game provider for Provider: {}", providerName);
            return null;
        }

        return provider.buildMediaUrl(mediaIdentifier, category);
    }

    /**
     * Reinitialize all API Provider
     */
    @Override
    public void reinitializeAll() {
        log.info("[ApiProviderRegistry] Re-initializing all API providers...");
        providers.values().forEach(ExternalApiProvider::initialize);
    }

    /**
     * Reinitialize All Api Provider if API Settings get edited
     * @param event: SettingUpdatedEvent event
     */
    @org.springframework.context.event.EventListener
    public void onSettingUpdated(SettingUpdatedEvent event) {
        if (SettingCategory.API.equals(event.category())) {
            reinitializeAll();
        }
    }

    /**
     * Retrieves the configured main Game API Provider if it is active and initialized
     * @return Optional containing the active main provider
     */
    @Override
    public Optional<AbstractGameApiProvider> getMainGameApiProvider() {
        String mainProviderName = settingsService.getSettingValueByKeyOr("main_game_api_provider", "IGDB");
        return getProvider(mainProviderName).filter(AbstractGameApiProvider::isInitialized);
    }
}