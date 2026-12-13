package org.fream.api.runtime;

import org.fream.api.APIException;
import org.fream.api.ApiDomain;
import org.fream.api.ExternalApiProvider;
import org.fream.api.dto.RuntimeReleaseForm;
import org.fream.settings.SettingsServiceInterface;

import java.util.List;

/**
 * Abstract base class for all runtime and emulator API providers
 */
public abstract class AbstractRuntimeApiProvider implements ExternalApiProvider {

    protected final SettingsServiceInterface settingsService;

    /**
     * Constructor for injecting the SettingsService
     * @param settingsService Service managing application settings
     */
    protected AbstractRuntimeApiProvider(SettingsServiceInterface settingsService) {
        this.settingsService = settingsService;
    }

    /**
     * Returns the target API domain category
     * @return ApiDomain RUNTIME
     */
    @Override
    public ApiDomain getDomain() {
        return ApiDomain.RUNTIME;
    }

    /**
     * Checks if this runtime API provider is active in the application settings
     * @return true if enabled, false otherwise
     */
    @Override
    public boolean isEnabled() {
        return settingsService.getBooleanSetting(getEnabledSettingKey(), true);
    }

    /**
     * Fetches a list of available releases for a specific repository
     * @param repoIdentifier Unique repository identifier, e.g. "owner/repo"
     * @param limit Maximum number of releases to return
     * @return List of RuntimeReleaseForm representing available releases
     * @throws APIException If fetching or parsing the releases fails
     */
    public abstract List<RuntimeReleaseForm> fetchReleases(String repoIdentifier, int limit) throws APIException;

    /**
     * Fetches only the latest release for a specific repository
     * @param repoIdentifier Unique repository identifier, e.g. "owner/repo"
     * @return RuntimeReleaseForm representing the latest release
     * @throws APIException If fetching or parsing the latest release fails
     */
    public abstract RuntimeReleaseForm fetchLatestRelease(String repoIdentifier) throws APIException;
}