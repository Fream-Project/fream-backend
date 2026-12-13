package org.fream.api;

import org.fream.api.game.AbstractGameApiProvider;
import org.fream.api.gif.AbstractGifApiProvider;
import org.fream.mediamanagement.MediaCategory;

import java.util.List;
import java.util.Optional;

/**
 * Public operations of ApiProviderRegistry for controllers, services and plugins
 */
public interface ApiProviderRegistryInterface {

    /**
     * Provider by name, active or not
     * @param name: String name of the provider
     * @param clazz: Class of the provider type
     * @return Optional provider if present
     */
    <T extends ExternalApiProvider> Optional<T> getProvider(String name, Class<T> clazz);

    /**
     * Game API provider by name
     * @param name: String name of the provider
     * @return Optional game provider if present
     */
    Optional<AbstractGameApiProvider> getProvider(String name);

    /**
     * All registered game API providers
     * @return List of game providers
     */
    List<AbstractGameApiProvider> getProviders();

    /**
     * All active GIF API providers
     * @return List of GIF providers
     */
    List<AbstractGifApiProvider> getActiveGifProviders();

    /**
     * Active main game API provider
     * @return AbstractGameApiProvider active one
     * @throws APIException no active provider
     */
    AbstractGameApiProvider getActiveGameProvider() throws APIException;

    /**
     * Full media URL of a provider, active provider if the name is empty or unknown
     * @param providerName: String name of the provider
     * @param mediaIdentifier: String id of the media at the provider
     * @param category: MediaCategory kind of media
     * @return String media URL
     */
    String buildMediaUrl(String providerName, String mediaIdentifier, MediaCategory category);

    /**
     * Reinitializes all API providers
     */
    void reinitializeAll();

    /**
     * Configured main game API provider if active and initialized
     * @return Optional main provider
     */
    Optional<AbstractGameApiProvider> getMainGameApiProvider();
}
