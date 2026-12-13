package org.fream.user.sso;

import org.fream.mediamanagement.FileUpload;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Service interface for managing SSO Providers
 */
public interface SsoProviderServiceInterface {
    /**
     * Deletes a provider with its banner
     * @param providerId: UUID of the provider
     */
    void deleteProvider(UUID providerId);
    /**
     * Provider by id
     * @param providerId: UUID of the provider
     * @return Optional provider
     */
    Optional<? extends SsoProvider> findById(UUID providerId);
    /**
     * All providers
     * @return List of providers
     */
    List<? extends SsoProvider> findAll();
    /**
     * Enabled providers for the login page
     * @return List of providers
     */
    List<? extends SsoProvider> findAllEnabled();
    /**
     * Replaces the banner of a provider
     * @param providerId: UUID of the provider
     * @param file: FileUpload image
     * @param uploaderUserId: UUID of the admin
     * @return UUID of the new banner media
     */
    UUID updateProviderBanner(UUID providerId, FileUpload file, UUID uploaderUserId) throws IOException;
    /**
     * Removes the banner of a provider
     * @param providerId: UUID of the provider
     */
    void removeProviderBanner(UUID providerId);
}