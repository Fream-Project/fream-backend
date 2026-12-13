import {apiFetch} from './api';
import {connectToTaskStream} from '$lib/taskStore';

/**
 * Represents a library with its associated properties
 */
export type Library = {
    uuid: string;
    name: string;
    folderPath: string;
    /**
     * Platform the scan gives new games of the library, null for none
     */
    defaultPlatformId: string | null;
};

/**
 * Represents the details of a library, including its name and scanned folders
 */
export type LibraryDetails = {
    name: string;
    scannedFolders: Record<string, string>;
};

/**
 * Creates a library manager to handle the state and operations related to libraries
 * @return object containing state and methods for managing libraries
 */
export function createLibraryManager() {
    let libraries = $state<Library[]>([]);
    let isLoading = $state(true);

    let manageDetails = $state<LibraryDetails | null>(null);
    let isDetailsLoading = $state(false);

    /**
     * Helper-Method: Fetches the list of libraries from the API and updates the state
     */
    async function fetchLibraries() {
        isLoading = true;
        try {
            // Fetch libraries from backend
            const data = await apiFetch<Record<string, {
                name: string; folderPath: string; defaultPlatformId: string | null
            }>>('/libraries');

            // Transform data into array of Library objects
            libraries = Object.entries(data || {}).map(([uuid, info]) => ({
                uuid,
                name: info.name,
                folderPath: info.folderPath,
                defaultPlatformId: info.defaultPlatformId ?? null
            }));
        } catch (e) {
            console.error("Error loading Libraries:", e);
        } finally {
            isLoading = false;
        }
    }

    /**
     * Helper-Method: Adds a new library with the specified name and folder path
     * @param name: string
     * @param folderPath: string
     * @param defaultPlatformId: string
     * @return Promise<{ success: boolean; error?: string }>
     */
    async function addLibrary(name: string, folderPath: string, defaultPlatformId: string): Promise<{ success: boolean; error?: string }> {
        if (!name || !folderPath) {
            return { success: false, error: 'Name and folder path cannot be empty.' };
        }
        try {
            await apiFetch('/library/add', {
                method: 'POST',
                body: JSON.stringify({ name, folderPath, defaultPlatformId: defaultPlatformId || null })
            });
            await fetchLibraries();
            return { success: true };
        } catch (e: any) {
            console.error("Failed to add library:", e);
            return { success: false, error: e.message || 'Error adding library' };
        }
    }

    /**
     * Helper-Method: Deletes a library by its UUID
     * @param uuid: string
     * @return Promise<{ success: boolean; error?: string }>
     */
    async function deleteLibrary(uuid: string): Promise<{ success: boolean; error?: string }> {
        try {
            const params = new URLSearchParams({ libraryUUID: uuid });
            await apiFetch(`/library/remove?${params.toString()}`, { method: 'POST' });
            await fetchLibraries();
            return { success: true };
        } catch (e: any) {
            console.error("Failed to delete library:", e);
            return { success: false, error: e.message || 'Error deleting library' };
        }
    }

    /**
     * Helper-Method: Fetches the details of a specific library by its UUID and updates the state
     * @param uuid: string
     */
    async function fetchLibraryDetails(uuid: string) {
        isDetailsLoading = true;
        manageDetails = null;
        try {
            const params = new URLSearchParams({ libraryUUID: uuid });
            manageDetails = await apiFetch<LibraryDetails>(`/library/details?${params.toString()}`);
        } catch (e) {
            console.error("Error fetching library details", e);
        } finally {
            isDetailsLoading = false;
        }
    }

    /**
     * Helper-Method: Updates the name and/or path of a library by its UUID
     * @param selectedLibUUID: string
     * @param editName: string
     * @param editPath: string
     * @param defaultPlatformId: string
     * @return Promise<{ success: boolean; error?: string }>
     */
    async function updateLibrary(selectedLibUUID: string, editName: string, editPath: string, defaultPlatformId: string): Promise<{ success: boolean; error?: string }> {
        try {
            const params = new URLSearchParams();
            params.append('libraryUUID', selectedLibUUID);
            if (editName) params.append('newName', editName);
            if (editPath) params.append('newLibraryPath', editPath);
            params.append('defaultPlatformId', defaultPlatformId);

            await apiFetch(`/library/update?${params.toString()}`, { method: 'POST' });
            await fetchLibraries();
            return { success: true };
        } catch (e: any) {
            console.error("Update failed", e);
            return { success: false, error: e.message || 'Error updating library' };
        }
    }

    /**
     * Helper-Method: Removes a scanned folder from a library by its UUID and folder name
     * @param libraryUUID: string
     * @param folderName: string
     * @param gameUUID: string
     * @return Promise<{ success: boolean; error?: string }>
     */
    async function removeScannedFolder(libraryUUID: string, folderName: string, gameUUID: string): Promise<{ success: boolean; error?: string }> {
        try {
            const params = new URLSearchParams({
                libraryUUID,
                scannedFolder: folderName,
                gameUUID
            });

            await apiFetch(`/library/removeScannedFolder?${params.toString()}`, { method: 'POST' });
            await fetchLibraryDetails(libraryUUID);
            return { success: true };
        } catch (e: any) {
            console.error("Error removing scanned folder", e);
            return { success: false, error: e.message || 'Err.' };
        }
    }

    /**
     * Helper-Method: Initiates a scan of a specific library by its UUID
     * @param uuid: string
     * @return Promise<{ success: boolean; error?: string }>
     */
    async function scanLibrary(uuid: string): Promise<{ success: boolean; error?: string }> {
        try {
            await connectToTaskStream("scan-library");
            const params = new URLSearchParams({ libraryUUID: uuid });
            await apiFetch(`/library/scan?${params.toString()}`, { method: 'POST' });
            return { success: true };
        } catch (e: any) {
            console.error("Error scanning library", e);
            return { success: false, error: e.message || 'Error scanning library' };
        }
    }

    /**
     * Helper-Method: Initiates a scan of all libraries
     * @return Promise<{ success: boolean; error?: string }>
     */
    async function scanAll(): Promise<{ success: boolean; error?: string }> {
        try {
            await connectToTaskStream("scan-library");
            await apiFetch('/library/scan/all', { method: 'POST' });
            return { success: true };
        } catch (e: any) {
            console.error("Error scanning all libraries", e);
            return { success: false, error: e.message || 'Error scanning all libraries' };
        }
    }

    return {
        get libraries() { return libraries; },
        get isLoading() { return isLoading; },
        get manageDetails() { return manageDetails; },
        get isDetailsLoading() { return isDetailsLoading; },

        fetchLibraries,
        addLibrary,
        fetchLibraryDetails,
        updateLibrary,
        removeScannedFolder,
        scanLibrary,
        scanAll,
        deleteLibrary
    };
}