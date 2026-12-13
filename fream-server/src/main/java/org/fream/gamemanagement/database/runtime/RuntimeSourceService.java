package org.fream.gamemanagement.database.runtime;

import org.fream.api.APIException;
import org.fream.api.ApiProviderRegistryInterface;
import org.fream.api.dto.RuntimeReleaseForm;
import org.fream.api.runtime.AbstractRuntimeApiProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Implementation of {@link RuntimeSourceServiceInterface} managing database operations
 * and connecting configured runtime sources with {@link ApiProviderRegistryInterface}.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class RuntimeSourceService implements RuntimeSourceServiceInterface {

    private final RuntimeSourceRepository repository;
    private final ApiProviderRegistryInterface apiProviderRegistry;

    /**
     * Creates a release source
     * @param name: String display name
     * @param providerName: String API provider e.g. GITHUB
     * @param repoIdentifier: String owner/repo
     * @param category: String category
     * @return RuntimeSourceEntity created
     */
    @Override
    public RuntimeSourceEntity createSource(String name, String providerName, String repoIdentifier, String category) {
        log.info("[RuntimeSourceService] Creating new runtime source '{}' for repo '{}'", name, repoIdentifier);
        RuntimeSourceEntity entity = new RuntimeSourceEntity(name, providerName, repoIdentifier, category);
        return repository.save(entity);
    }

    /**
     * Updates a release source
     * @param id: UUID of the source
     * @param name: String display name
     * @param providerName: String API provider
     * @param repoIdentifier: String owner/repo
     * @param category: String category
     * @param enabled: boolean active
     * @return RuntimeSourceEntity updated
     */
    @Override
    public RuntimeSourceEntity updateSource(UUID id, String name, String providerName, String repoIdentifier, String category, boolean enabled) {
        log.info("[RuntimeSourceService] Updating runtime source ID '{}'", id);
        RuntimeSourceEntity entity = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Runtime source not found for ID: " + id));

        entity.setName(name);
        entity.setProviderName(providerName);
        entity.setRepoIdentifier(repoIdentifier);
        entity.setCategory(category);
        entity.setEnabled(enabled);

        return repository.save(entity);
    }

    /**
     * Deletes a release source
     * @param id: UUID of the source
     */
    @Override
    public void deleteSource(UUID id) {
        log.info("[RuntimeSourceService] Deleting runtime source ID '{}'", id);
        repository.deleteById(id);
    }

    @Override
    public List<RuntimeSourceEntity> getAllSources() {
        return repository.findAll();
    }

    /**
     * Release source by id
     * @param id: UUID of the source
     * @return Optional source
     */
    @Override
    public Optional<RuntimeSourceEntity> getSourceById(UUID id) {
        return repository.findById(id);
    }

    /**
     * Releases of a source from its provider
     * @param sourceId: UUID of the source
     * @param limit: int maximum number
     * @return List of releases
     * @throws APIException unknown source or provider failed
     */
    @Override
    public List<RuntimeReleaseForm> fetchReleasesForSource(UUID sourceId, int limit) throws APIException {
        RuntimeSourceEntity source = repository.findById(sourceId)
                .orElseThrow(() -> new APIException("Runtime-System", "Runtime source not found for ID: " + sourceId));

        AbstractRuntimeApiProvider provider = resolveProvider(source.getProviderName());
        return provider.fetchReleases(source.getRepoIdentifier(), limit);
    }

    /**
     * Latest release of a source
     * @param sourceId: UUID of the source
     * @return RuntimeReleaseForm latest
     * @throws APIException unknown source or provider failed
     */
    @Override
    public RuntimeReleaseForm fetchLatestReleaseForSource(UUID sourceId) throws APIException {
        RuntimeSourceEntity source = repository.findById(sourceId)
                .orElseThrow(() -> new APIException("Runtime-System", "Runtime source not found for ID: " + sourceId));

        AbstractRuntimeApiProvider provider = resolveProvider(source.getProviderName());
        return provider.fetchLatestRelease(source.getRepoIdentifier());
    }

    /**
     * Helper method to resolve the registered {@link AbstractRuntimeApiProvider} bean by name
     * @param providerName Identifier of the API provider, e.g. "GITHUB"
     * @return Resolved AbstractRuntimeApiProvider instance
     * @throws APIException If no provider matches the given name
     */
    private AbstractRuntimeApiProvider resolveProvider(String providerName) throws APIException {
        return apiProviderRegistry
                .getProvider(providerName, AbstractRuntimeApiProvider.class)
                .orElseThrow(() -> new APIException("Runtime-System", "No runtime API provider registered for name: " + providerName));
    }
}