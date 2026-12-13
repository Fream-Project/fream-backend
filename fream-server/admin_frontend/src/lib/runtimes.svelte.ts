import {apiFetch, apiUpload} from './api';

/**
 * Represents a runtime source, including its ID, name, provider name, repository identifier, category
 * and enabled status
 */
export type RuntimeSource = {
    id: string;
    name: string;
    providerName: string;
    repoIdentifier: string;
    category: string;
    enabled: boolean;
};

/**
 * Represents a runtime release, including its repository, version tag, release name, download URL,
 * archive filename, size in bytes and published date
 */
export type RuntimeRelease = {
    repository: string;
    versionTag: string;
    releaseName: string;
    downloadUrl: string;
    archiveFilename: string;
    sizeBytes: number;
    publishedAt: string;
};

/**
 * Represents an installed runtime package on the server
 */
export type InstalledRuntime = {
    id: string;
    name: string;
    versionTag: string;
    category: string;
    archiveFilename?: string;
    sizeBytes?: number;
};

/**
 * Creates a runtime manager to handle the state and operations related to runtime sources, releases
 * and installed runtimes
 */
export function createRuntimeManager() {
    let sources = $state<RuntimeSource[]>([]);
    let installedRuntimes = $state<InstalledRuntime[]>([]);
    let activeReleases = $state<Record<string, RuntimeRelease[]>>({});
    let isLoading = $state(true);
    let errorMessage = $state<string | null>(null);

    /**
     * Loads the release sources
     */
    async function fetchSources() {
        isLoading = true;
        errorMessage = null;
        try {
            const data = await apiFetch<RuntimeSource[]>('/gm/runtime-sources');
            sources = data || [];
        } catch (e: any) {
            console.error(e);
            errorMessage = e.message || 'Error loading runtime sources.';
        } finally {
            isLoading = false;
        }
    }

    /**
     * Loads the installed runtimes
     */
    async function fetchInstalledRuntimes() {
        try {
            const data = await apiFetch<InstalledRuntime[]>('/gm/runtimes/installed');
            installedRuntimes = data || [];
        } catch (e: any) {
            console.error('Failed to fetch installed runtimes:', e);
        }
    }

    /**
     * Loads one runtime
     * @param id: string runtime id
     * @return Promise<InstalledRuntime | null> runtime, null if missing
     */
    async function getRuntimeById(id: string): Promise<InstalledRuntime | null> {
        try {
            return await apiFetch<InstalledRuntime>(`/gm/runtimes/${id}`);
        } catch (e: any) {
            console.error(`Failed to fetch runtime ${id}:`, e);
            return null;
        }
    }

    /**
     * Loads the releases of a source
     * @param sourceId: string source id
     */
    async function fetchReleasesForSource(sourceId: string) {
        try {
            const data = await apiFetch<RuntimeRelease[]>(`/gm/runtime-sources/${sourceId}/releases?limit=0`);
            activeReleases[sourceId] = data || [];
        } catch (e: any) {
            console.error(`Error loading releases for source ${sourceId}:`, e);
        }
    }

    /**
     * Adds a release source
     * @param name: string display name
     * @param providerName: string API provider
     * @param repoIdentifier: string owner/repo
     * @param category: string category
     * @return Promise<{ success: boolean, error?: string }> result
     */
    async function addSource(name: string, providerName: string, repoIdentifier: string, category: string): Promise<{ success: boolean; error?: string }> {
        try {
            await apiFetch('/gm/runtime-sources/add', {
                method: 'POST',
                body: JSON.stringify({ name, providerName, repoIdentifier, category })
            });
            await fetchSources();
            return { success: true };
        } catch (e: any) {
            return { success: false, error: e.message || 'Failed to add runtime source.' };
        }
    }

    /**
     * Deletes a release source
     * @param id: string source id
     * @return Promise<{ success: boolean, error?: string }> result
     */
    async function deleteSource(id: string): Promise<{ success: boolean; error?: string }> {
        try {
            await apiFetch(`/gm/runtime-sources/remove?id=${id}`, { method: 'POST' });
            await fetchSources();
            return { success: true };
        } catch (e: any) {
            return { success: false, error: e.message || 'Failed to delete runtime source.' };
        }
    }

    /**
     * Deletes a runtime
     * @param id: string runtime id
     * @return Promise<{ success: boolean, error?: string }> result
     */
    async function deleteInstalledRuntime(id: string): Promise<{ success: boolean; error?: string }> {
        try {
            await apiFetch(`/gm/runtimes/remove?id=${id}`, { method: 'POST' });
            await fetchInstalledRuntimes();
            return { success: true };
        } catch (e: any) {
            return { success: false, error: e.message || 'Failed to delete installed runtime.' };
        }
    }

    /**
     * Downloads a release as runtime
     * @param sourceId: string source id
     * @param release: RuntimeRelease release
     * @return Promise<object> result
     */
    async function downloadReleaseToServer(sourceId: string, release: RuntimeRelease): Promise<{ success: boolean; taskName?: string; error?: string }> {
        try {
            const res = await apiFetch<{ taskName?: string }>('/gm/runtimes/download', {
                method: 'POST',
                body: JSON.stringify({
                    sourceId,
                    versionTag: release.versionTag,
                    downloadUrl: release.downloadUrl,
                    archiveFilename: release.archiveFilename,
                    sizeBytes: release.sizeBytes
                })
            });
            return { success: true, taskName: res?.taskName };
        } catch (e: any) {
            return { success: false, error: e.message || 'Failed to trigger server download.' };
        }
    }

    /**
     * Adds a runtime from a file of this computer, firmware or emulator builds that are not on GitHub
     * @param file: File
     * @param name: string
     * @param versionTag: string
     * @param category: string
     * @param onProgress: (share: number) => void
     * @return Promise<{ success: boolean; error?: string }>
     */
    async function uploadRuntime(file: File, name: string, versionTag: string, category: string, onProgress: (share: number) => void): Promise<{ success: boolean; error?: string }> {
        const form = new FormData();
        form.append('file', file);
        form.append('name', name);
        form.append('versionTag', versionTag);
        form.append('category', category);
        try {
            await apiUpload<InstalledRuntime>('/gm/runtimes/upload', form, onProgress);
            await fetchInstalledRuntimes();
            return { success: true };
        } catch (e: any) {
            return { success: false, error: e.message || 'Failed to upload runtime.' };
        }
    }

    return {
        get sources() { return sources; },
        get installedRuntimes() { return installedRuntimes; },
        get activeReleases() { return activeReleases; },
        get isLoading() { return isLoading; },
        get errorMessage() { return errorMessage; },

        fetchSources,
        fetchInstalledRuntimes,
        getRuntimeById,
        fetchReleasesForSource,
        addSource,
        deleteSource,
        deleteInstalledRuntime,
        downloadReleaseToServer,
        uploadRuntime
    };
}