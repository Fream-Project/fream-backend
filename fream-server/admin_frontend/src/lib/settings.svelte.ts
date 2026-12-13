import {apiFetch} from './api';

/**
 * Represents a single setting item with its key, name, value and optional default value
 */
export type SettingItem = {
    key: string;
    name: string;
    value: string;
    defaultValue?: string;
    /**
     * Key, token or password: the server never sends its value, only whether it is set
     */
    secret?: boolean;
    isSet?: boolean;
};

export type SettingsMap = Record<string, Record<string, SettingItem>>;

/**
 * Represents a configured SSO Provider entity from the backend
 */
export type SsoProvider = {
    id: string;
    name: string;
    enabled: boolean;
    bannerMediaId: string | null;
    openIdEndpoint: string;
    clientId: string;
    /**
     * The secret itself is never sent
     */
    clientSecretSet: boolean;
    allowNewUsers: boolean;
    assignDefaultRoles: boolean;
    requireMappedGroup: boolean;
    roleMappings: { group: string; roleId: string }[];
    roleClaim: string | null;
    additionalScopes: string | null;
    disableHttpsDiscovery: boolean;
    disablePushedAuthorization: boolean;
    doNotValidateEndpoints: boolean;
    doNotValidateIssuer: boolean;
    doNotLoadProfile: boolean;
    schemeOverride: string | null;
    portOverride: number | null;
};

/**
 * Form payload for creating or updating an SSO Provider
 */
export type SsoProviderForm = {
    name: string;
    enabled: boolean;
    openIdEndpoint: string;
    clientId: string;
    clientSecret: string;
    allowNewUsers: boolean;
    assignDefaultRoles: boolean;
    requireMappedGroup: boolean;
    roleMappings: { group: string; roleId: string }[];
    roleClaim: string;
    additionalScopes: string;
    disableHttpsDiscovery: boolean;
    disablePushedAuthorization: boolean;
    doNotValidateEndpoints: boolean;
    doNotValidateIssuer: boolean;
    doNotLoadProfile: boolean;
    schemeOverride: string;
    portOverride: number | null;
};

/**
 * Creates a settings manager to handle application settings and SSO providers
 * @return object containing state and methods for managing settings and SSO providers
 */
export function createSettingsManager() {
    let settingsData = $state<SettingsMap>({});
    let ssoProviders = $state<SsoProvider[]>([]);
    let isLoading = $state(true);

    /**
     * Fetches all settings and SSO providers from the backend
     */
    async function fetchSettings() {
        isLoading = true;
        try {
            const [data, providers] = await Promise.all([
                apiFetch<SettingsMap>('/settings/get').catch(() => ({})),
                apiFetch<SsoProvider[]>('/sso/providers').catch(() => [])
            ]);
            settingsData = data || {};
            ssoProviders = providers || [];
        } catch (error) {
            console.error("Error while loading Settings:", error);
        } finally {
            isLoading = false;
        }
    }

    /**
     * Refreshes the list of SSO providers
     */
    async function fetchSsoProviders() {
        try {
            const providers = await apiFetch<SsoProvider[]>('/sso/providers');
            ssoProviders = providers || [];
        } catch (error) {
            console.error("Error while loading SSO Providers:", error);
        }
    }

    /**
     * Helper-Method: Saves a setting by its key and value, updating the local state upon success
     * @param key: string
     * @param value: string
     * @return Promise<{ success: boolean; error?: string }>
     */
    async function saveSetting(key: string, value: string): Promise<{ success: boolean; error?: string }> {
        try {
            // Send setting to the backend API
            const params = new URLSearchParams({ key, value });
            await apiFetch(`/settings/set?${params.toString()}`, { method: 'POST' });

            // Update local state to reflect the change
            for (const categoryKey of Object.keys(settingsData)) {
                for (const itemUuid of Object.keys(settingsData[categoryKey])) {
                    if (settingsData[categoryKey][itemUuid].key === key) {
                        settingsData[categoryKey][itemUuid].value = value;
                    }
                }
            }

            return { success: true };
        } catch (error: any) {
            console.error("Save failed:", error);
            return {
                success: false,
                error: error.message || 'Error saving setting.'
            };
        }
    }

    /**
     * Creates a new SSO Provider and optionally uploads a banner file
     * @param form: SsoProviderForm
     * @param bannerFile: File | null
     * @return Promise<{ success: boolean; error?: string }>
     */
    async function createSsoProvider(form: SsoProviderForm, bannerFile?: File | null): Promise<{ success: boolean; error?: string }> {
        try {
            const created = await apiFetch<SsoProvider>('/sso/provider/create', {
                method: 'POST',
                body: JSON.stringify(form)
            });

            if (bannerFile && created?.id) {
                await uploadSsoBanner(created.id, bannerFile);
            }

            await fetchSsoProviders();
            return { success: true };
        } catch (error: any) {
            console.error("Failed to create SSO provider:", error);
            return { success: false, error: error.message || 'Failed to create SSO provider.' };
        }
    }

    /**
     * Updates an existing SSO Provider and optionally uploads a new banner file
     * @param providerId: string
     * @param form: SsoProviderForm
     * @param bannerFile: File | null
     * @return Promise<{ success: boolean; error?: string }>
     */
    async function updateSsoProvider(providerId: string, form: SsoProviderForm, bannerFile?: File | null): Promise<{ success: boolean; error?: string }> {
        try {
            await apiFetch<SsoProvider>(`/sso/provider/${providerId}/edit`, {
                method: 'POST',
                body: JSON.stringify(form)
            });

            if (bannerFile) {
                await uploadSsoBanner(providerId, bannerFile);
            }

            await fetchSsoProviders();
            return { success: true };
        } catch (error: any) {
            console.error("Failed to update SSO provider:", error);
            return { success: false, error: error.message || 'Failed to update SSO provider.' };
        }
    }

    /**
     * Deletes an SSO Provider by its UUID
     * @param providerId: string
     * @return Promise<{ success: boolean; error?: string }>
     */
    async function deleteSsoProvider(providerId: string): Promise<{ success: boolean; error?: string }> {
        try {
            await apiFetch(`/sso/provider/${providerId}/delete`, { method: 'DELETE' });
            ssoProviders = ssoProviders.filter(p => p.id !== providerId);
            return { success: true };
        } catch (error: any) {
            console.error("Failed to delete SSO provider:", error);
            return { success: false, error: error.message || 'Failed to delete SSO provider.' };
        }
    }

    /**
     * Uploads a banner image for a specific SSO Provider
     * @param providerId: string
     * @param file: File
     * @return Promise<{ success: boolean; error?: string }>
     */
    async function uploadSsoBanner(providerId: string, file: File): Promise<{ success: boolean; error?: string }> {
        try {
            const formData = new FormData();
            formData.append('file', file);

            await apiFetch(`/sso/provider/${providerId}/banner`, {
                method: 'POST',
                body: formData
            });

            await fetchSsoProviders();
            return { success: true };
        } catch (error: any) {
            console.error("Failed to upload SSO banner:", error);
            return { success: false, error: error.message || 'Failed to upload banner.' };
        }
    }

    /**
     * Removes the banner image from a specific SSO Provider
     * @param providerId: string
     * @return Promise<{ success: boolean; error?: string }>
     */
    async function removeSsoBanner(providerId: string): Promise<{ success: boolean; error?: string }> {
        try {
            await apiFetch(`/sso/provider/${providerId}/banner`, { method: 'DELETE' });
            await fetchSsoProviders();
            return { success: true };
        } catch (error: any) {
            console.error("Failed to remove SSO banner:", error);
            return { success: false, error: error.message || 'Failed to remove banner.' };
        }
    }

    return {
        get settingsData() { return settingsData; },
        get ssoProviders() { return ssoProviders; },
        get isLoading() { return isLoading; },

        fetchSettings,
        fetchSsoProviders,
        saveSetting,
        createSsoProvider,
        updateSsoProvider,
        deleteSsoProvider,
        uploadSsoBanner,
        removeSsoBanner
    };
}