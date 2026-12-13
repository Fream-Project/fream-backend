package org.fream.gamemanagement.database.runtime;

import org.fream.api.APIException;
import org.fream.api.dto.RuntimeReleaseForm;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Service interface for managing runtime release sources and fetching external releases
 */
public interface RuntimeSourceServiceInterface {

    /**
     * Creates and saves a new runtime source repository configuration
     * @param name Display name for the source
     * @param providerName API provider identifier, e.g. "GITHUB"
     * @param repoIdentifier Repository path, e.g. "GloriousEggroll/proton-ge-custom"
     * @param category Target category, e.g. "Proton"
     * @return Created RuntimeSourceEntity
     */
    RuntimeSource createSource(String name, String providerName, String repoIdentifier, String category);

    /**
     * Updates an existing runtime source configuration
     * @param id UUID of the source to update
     * @param name New display name
     * @param providerName New API provider name
     * @param repoIdentifier New repository identifier
     * @param category New category name
     * @param enabled Active status
     * @return Updated RuntimeSourceEntity
     */
    RuntimeSource updateSource(UUID id, String name, String providerName, String repoIdentifier, String category, boolean enabled);

    /**
     * Deletes a runtime source configuration by its UUID
     * @param id UUID of the source to delete
     */
    void deleteSource(UUID id);

    /**
     * Retrieves all registered runtime sources
     * @return List of all RuntimeSourceEntity instances
     */
    List<? extends RuntimeSource> getAllSources();

    /**
     * Retrieves a runtime source by its UUID
     * @param id UUID of the source
     * @return Optional containing the RuntimeSourceEntity if found
     */
    Optional<? extends RuntimeSource> getSourceById(UUID id);

    /**
     * Fetches available releases from the external provider linked to the given source ID
     * @param sourceId UUID of the RuntimeSourceEntity
     * @param limit Maximum number of releases to fetch
     * @return List of RuntimeReleaseForm
     * @throws APIException On missing source, uninitialized provider, or network failure
     */
    List<RuntimeReleaseForm> fetchReleasesForSource(UUID sourceId, int limit) throws APIException;

    /**
     * Fetches the latest published release from the external provider linked to the given source ID
     * @param sourceId UUID of the RuntimeSourceEntity
     * @return RuntimeReleaseForm representing the latest release
     * @throws APIException On missing source, uninitialized provider, or network failure
     */
    RuntimeReleaseForm fetchLatestReleaseForSource(UUID sourceId) throws APIException;
}