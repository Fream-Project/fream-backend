import {apiFetch} from './api';
import {saveConfigErrorText, type SaveEntry} from '$lib/saveEntries';

const BASE_URL = import.meta.env?.VITE_API_BASE_URL || '';

/**
 * Represents the details of a game executor, including its name, operator name,
 * operating system and optional Proton version identifier
 */
export type GameExecutorDetails = {
    name: string;
    operatorName: string;
    /**
     * System of the client the executor runs on
     */
    hostOs?: string;
    protonVersionIdentifier?: string;
};

/**
 * Represents a unique identifier for a game provided by an external provider
 */
export type ProviderIdentifier = {
    providerName: string;
    externalId: string;
};

/**
 * Represents information about an API provider, including its name and whether it is active
 */
export type ApiProviderInfo = {
    name: string;
    active: boolean;
};


/**
 * Represents a game item with various properties such as title, description, release year
 */
export type GameItem = {
    uuid: string;
    title: string;
    description?: string;
    releaseYear?: string;
    rating?: number;
    libraryName?: string;
    libraryUUID?: string;
    mntPath?: string;
    mntSize?: string;
    coverMediaId?: string | null;
    bannerMediaId?: string | null;
    logoMediaId?: string | null;
    screenshotMediaIds?: string[];
    trailerMediaIds?: string[];
    identified?: boolean;
    genres?: string;
    tagIds?: string[];
    saveEntries?: SaveEntry[];
    execPath?: string;
    /**
     * Platform the game runs on natively, null when not set
     */
    platformId?: string | null;
    platformName?: string | null;
    providerIdentifiers?: ProviderIdentifier[];
    gameExecutors?: Record<string, GameExecutorDetails>;
};

/**
 * Represents a search result for a game, including its name, release year, cover ID and optional provider name
 */
export type SearchResultGame = {
    name: string;
    year: number;
    cover_id: string;
    coverUrl?: string;
    igdbID: string;
    providerName?: string;
};

/**
 * Represents the available media for a game, including covers, logos, artworks,
 * screenshots and trailers
 */
export type AvailableMediaForm = {
    covers: string[];
    logos: string[];
    artworks: string[];
    screenshots: string[];
    trailers: string[];
};

/**
 * Represents the form data for editing a game, including its UUID, title, description, release year, save entries, exec path and genres
 */
export type EditGameForm = {
    uuid: string;
    title: string;
    description: string;
    releaseYear: string;
    /**
     * Replaces all save entries of the game, bindings GAME / GROUP
     */
    saveEntries: SaveEntry[];
    execPath: string;
    genres: string[];
    /**
     * Platform id, empty for none
     */
    platformId: string;
};

/**
 * Creates a game manager to handle the state and operations related to games, providers, executors and media
 * @return object containing state and methods for managing games, providers, executors and media
 */
/**
 * 'all', 'none', no platform set or the id of a platform
 */
export type GamePlatformFilter = string;

export const PAGE_SIZES = [10, 20, 50, 100, 200, 0];
const PAGE_SIZE_KEY = 'fream_admin_games_page_size';

/**
 * Helper Method: Page size saved in the browser
 * @return number size, 50 if none
 */
function loadPageSize(): number {
    try {
        const saved = localStorage.getItem(PAGE_SIZE_KEY);
        if (saved !== null && PAGE_SIZES.includes(Number(saved))) return Number(saved);
    } catch {
        // storage unavailable
    }
    return 50;
}

/**
 * Helper Method: Game matches the platform filter
 * @param game: GameItem game
 * @param platform: GamePlatformFilter all, none or a platform id
 * @return boolean true if shown
 */
function matchesPlatform(game: GameItem, platform: GamePlatformFilter): boolean {
    if (platform === 'all') return true;
    if (platform === 'none') return !game.platformId;
    return game.platformId === platform;
}

/**
 * State and actions of the game list
 * @return object game manager
 */
export function createGameManager() {
    let games = $state<GameItem[]>([]);
    let providers = $state<ApiProviderInfo[]>([]);
    let allExecutors = $state<Record<string, any>>({});
    let availableGenres = $state<string[]>([]);
    let isLoading = $state(true);

    let searchQuery = $state('');
    let expandedRows = $state<Record<string, boolean>>({});

    // Filters: same behaviour as the client's catalog
    let selectedGenres = $state<string[]>([]);
    let selectedPlatform = $state<GamePlatformFilter>('all');
    let yearQuery = $state('');
    let sortBy = $state<'title' | 'year'>('title');
    let sortOrder = $state<'asc' | 'desc'>('asc');

    // Pagination, page size 0 = all, remembered in the browser
    let page = $state(1);
    let pageSize = $state(loadPageSize());

    let filteredGames = $derived(
        games
            .filter(game => {
                const query = searchQuery.trim().toLowerCase();
                const matchesSearch = query === ''
                    || (game.title || '').toLowerCase().includes(query)
                    || (game.genres || '').toLowerCase().includes(query);

                const gameGenres = game.genres ? game.genres.split(',').map(g => g.trim()) : [];
                const matchesGenres = selectedGenres.length === 0 || selectedGenres.every(g => gameGenres.includes(g));

                const matchesYear = yearQuery.trim() === '' || String(game.releaseYear || '').includes(yearQuery.trim());

                return matchesSearch && matchesGenres && matchesYear && matchesPlatform(game, selectedPlatform);
            })
            .sort((a, b) => {
                let res = 0;
                if (sortBy === 'title') {
                    res = (a.title || '').localeCompare(b.title || '');
                } else {
                    res = (Number(a.releaseYear) || 0) - (Number(b.releaseYear) || 0);
                }
                return sortOrder === 'desc' ? -res : res;
            })
    );

    let pageCount = $derived(pageSize > 0 ? Math.max(1, Math.ceil(filteredGames.length / pageSize)) : 1);

    let pagedGames = $derived(
        pageSize > 0 ? filteredGames.slice((page - 1) * pageSize, page * pageSize) : filteredGames
    );

    /**
     * Genres that occur in the games, filter list
     */
    let gameGenres = $derived(
        [...new Set(games.flatMap(g => (g.genres || '').split(',').map(x => x.trim()).filter(Boolean)))].sort()
    );

    /**
     * Changes and saves the page size
     * @param size: number entries per page, 0 for all
     */
    function setPageSize(size: number) {
        pageSize = size;
        page = 1;
        try {
            localStorage.setItem(PAGE_SIZE_KEY, String(size));
        } catch {
            // ignore
        }
    }

    /**
     * Opens a page
     * @param p: number page, starts at 1
     */
    function setPage(p: number) {
        page = Math.min(Math.max(1, p), pageCount);
    }

    /**
     * Filters changed: back to page 1, setters below
     */
    function resetPage() {
        page = 1;
    }

    /**
     * Resets search and filters
     */
    function clearFilters() {
        searchQuery = '';
        selectedGenres = [];
        selectedPlatform = 'all';
        yearQuery = '';
        resetPage();
    }

    /**
     * Helper-Method: Loads the list of providers from the API and updates the state
     */
    async function loadProviders() {
        try {
            providers = await apiFetch<ApiProviderInfo[]>('/providers');
        } catch (e) {
            console.error("Error loading Providers:", e);
        }
    }

    /**
     * Helper-Method: Loads the list of games from the API and updates the state
     */
    async function loadGames() {
        isLoading = true;
        try {
            const data = await apiFetch<Record<string, Omit<GameItem, 'uuid'>>>('/games');

            games = Object.entries(data || {}).map(([uuid, info]) => ({
                uuid,
                ...info
            }));
        } catch (e) {
            console.error("Error loading Games:", e);
        } finally {
            isLoading = false;
        }
    }

    /**
     * Helper-Method: Loads the list of all executors from the API and updates the state
     */
    async function loadAllExecutors() {
        try {
            allExecutors = await apiFetch<Record<string, any>>('/executor');
        } catch (e) {
            console.error("Error loading Executors:", e);
        }
    }

    /**
     * Helper-Method: Loads the list of available genres from the API and updates the state
     */
    async function loadGenres() {
        try {
            const data = await apiFetch<Record<string, string>>('/genres');
            availableGenres = Object.values(data || {});
        } catch (e) {
            console.error("Error loading Genres:", e);
        }
    }

    /**
     * Helper-Method: Ignores a game by its UUID, updates the state and reloads the games
     * @param uuid: string
     * @return Promise<{ success: boolean; error?: string }>
     */
    async function ignoreGame(uuid: string): Promise<{ success: boolean; error?: string }> {
        try {
            const params = new URLSearchParams({ gameUUID: uuid });
            await apiFetch(`/game/ignore?${params.toString()}`, { method: 'POST' });
            await loadGames();
            return { success: true };
        } catch (e: any) {
            console.error(e);
            return { success: false, error: e.message || 'Error ignoring game.' };
        }
    }

    /**
     * Helper-Method: Adds an executor to a game, updates the state and reloads the games
     * @param gameUuid: string
     * @param selectedExecToAdd: string
     * @return Promise<{ success: boolean; error?: string }>
     */
    async function submitAddExecutor(gameUuid: string, selectedExecToAdd: string): Promise<{ success: boolean; error?: string }> {
        if (!selectedExecToAdd) {
            return { success: false, error: 'No executor selected.' };
        }
        try {
            const params = new URLSearchParams({ gameUUID: gameUuid, gameExecutorUUID: selectedExecToAdd });
            await apiFetch(`/game/executor/add?${params.toString()}`, { method: 'POST' });
            await loadGames();
            return { success: true };
        } catch (e: any) {
            console.error(e);
            return { success: false, error: e.message || 'Error adding executor.' };
        }
    }

    /**
     * Helper-Method: Removes an executor from a game, updates the state and reloads the games
     * @param gameUuid: string
     * @param execUuid: string
     * @return Promise<{ success: boolean; error?: string }>
     */
    async function removeExecutor(gameUuid: string, execUuid: string): Promise<{ success: boolean; error?: string }> {
        try {
            const params = new URLSearchParams({ gameUUID: gameUuid, gameExecutorUUID: execUuid });
            await apiFetch(`/game/executor/remove?${params.toString()}`, { method: 'POST' });
            await loadGames();
            return { success: true };
        } catch (e: any) {
            console.error(e);
            return { success: false, error: e.message || 'Error removing executor.' };
        }
    }

    /**
     * Helper-Method: Edits a game, updates the state and reloads the games
     * @param editForm: EditGameForm
     * @return Promise<{ success: boolean; error?: string }>
     */
    async function editGame(editForm: EditGameForm): Promise<{ success: boolean; error?: string }> {
        try {
            await apiFetch('/game/edit', {
                method: 'POST',
                body: JSON.stringify(editForm)
            });
            await loadGames();
            await loadGenres();
            return { success: true };
        } catch (e: any) {
            console.error("Error editing game:", e);
            return { success: false, error: saveConfigErrorText(e.message || '') ?? (e.message || 'Error editing game.') };
        }
    }

    /**
     * Helper-Method: Searches for game metadata based on a search term and provider name
     * @param searchTerm: string
     * @param providerName: string
     * @return Promise<SearchResultGame[]>
     */
    async function searchGameMetadata(searchTerm: string, providerName?: string): Promise<SearchResultGame[]> {
        if (!searchTerm.trim()) return [];
        try {
            const params = new URLSearchParams({ searchTerm });
            if (providerName) params.append('providerName', providerName);
            return await apiFetch<SearchResultGame[]>(`/game/metadata/search?${params.toString()}`);
        } catch (e) {
            console.error("Error searching metadata:", e);
            return [];
        }
    }

    /**
     * Helper-Method: Identifies a game by its UUID and provider game ID, updates the state and reloads the games
     * @param gameUuid: string
     * @param providerGameId: string
     * @param providerName: string
     * @return Promise<{ success: boolean; error?: string }>
     */
    async function identifyGame(gameUuid: string, providerGameId: string, providerName?: string): Promise<{ success: boolean; error?: string }> {
        try {
            const params = new URLSearchParams({ gameUUID: gameUuid, providerGameId });
            if (providerName) {
                params.append('providerName', providerName);
            }
            await apiFetch(`/game/identify?${params.toString()}`, { method: 'POST' });
            await loadGames();
            return { success: true };
        } catch (e: any) {
            console.error("Error identifying game:", e);
            return { success: false, error: e.message || 'Error identifying game.' };
        }
    }

    /**
     * Helper-Method: Fetches the list of available media for a game from the API and updates the state
     * @param providerGameId: string
     * @param providerName: string
     * @return Promise<AvailableMediaForm>
     */
    async function fetchAvailableMedia(providerGameId: string, providerName?: string): Promise<AvailableMediaForm> {
        try {
            const params = new URLSearchParams({ providerGameId });
            if (providerName) {
                params.append('providerName', providerName);
            }
            return await apiFetch<AvailableMediaForm>(`/game/media/available?${params.toString()}`);
        } catch (e) {
            console.error("Error fetching available media:", e);
            return { covers: [], logos: [], artworks: [], screenshots: [], trailers: [] };
        }
    }

    /**
     * Helper-Method: Adds media to a game from a provider, updates the state and reloads the games
     * @param gameUuid: string
     * @param mediaIdentifier: string
     * @param category: string
     * @param providerName: string
     * @return Promise<{ success: boolean; error?: string }>
     */
    async function addMediaFromProvider(gameUuid: string, mediaIdentifier: string, category: string, providerName?: string): Promise<{ success: boolean; error?: string }> {
        try {
            const params = new URLSearchParams({
                gameUUID: gameUuid,
                mediaIdentifier,
                category
            });
            if (providerName) {
                params.append('providerName', providerName);
            }
            await apiFetch(`/game/media/add?${params.toString()}`, { method: 'POST' });
            await loadGames();
            return { success: true };
        } catch (e: any) {
            console.error("Error adding media from provider:", e);
            return { success: false, error: e.message || 'Error adding media from provider.' };
        }
    }

    /**
     * Helper-Method: Removes media from a game, updates the state and reloads the games
     * @param gameUuid: string
     * @param mediaUuid: string
     * @param category: string
     * @return Promise<{ success: boolean; error?: string }>
     */
    async function removeGameMedia(gameUuid: string, mediaUuid: string, category: string): Promise<{ success: boolean; error?: string }> {
        try {
            const params = new URLSearchParams({
                gameUUID: gameUuid,
                mediaUUID: mediaUuid,
                category
            });
            await apiFetch(`/game/media/remove?${params.toString()}`, { method: 'POST' });
            await loadGames();
            return { success: true };
        } catch (e: any) {
            console.error("Error removing game media:", e);
            return { success: false, error: e.message || 'Error removing game media.' };
        }
    }

    /**
     * Helper-Method: Uploads media for a game, updates the state and reloads the games
     * @param gameUuid: string
     * @param category: string
     * @param file: File
     * @return Promise<{ success: boolean; error?: string }>
     */
    async function uploadGameMedia(gameUuid: string, category: string, file: File): Promise<{ success: boolean; error?: string }> {
        try {
            const formData = new FormData();
            formData.append('file', file);
            formData.append('category', category);

            const token = localStorage.getItem('token');

            const uploadRes = await fetch(`${BASE_URL}/media/upload`, {
                method: 'POST',
                headers: {
                    ...(token ? { 'Authorization': `Bearer ${token}` } : {})
                },
                body: formData
            });

            if (!uploadRes.ok) {
                const errText = await uploadRes.text();
                return {
                    success: false,
                    error: errText || 'File upload failed.'
                };
            }

            const { mediaId } = await uploadRes.json();

            const params = new URLSearchParams({
                gameUUID: gameUuid,
                mediaIdentifier: String(mediaId),
                category
            });

            await apiFetch(`/game/media/add?${params.toString()}`, { method: 'POST' });

            await loadGames();
            return { success: true };

        } catch (e: unknown) {
            const errorMessage = e instanceof Error ? e.message : 'Error uploading game media.';
            console.error("Error uploading game media:", e);
            return { success: false, error: errorMessage };
        }
    }

    /**
     * Helper-Method: Toggles the expanded state of a game row in the UI
     * @param uuid: string
     */
    function toggleRow(uuid: string) {
        expandedRows[uuid] = !expandedRows[uuid];
    }

    return {
        get games() { return games; },
        get providers() { return providers; },
        get filteredGames() { return filteredGames; },
        get allExecutors() { return allExecutors; },
        get availableGenres() { return availableGenres; },
        get isLoading() { return isLoading; },
        get searchQuery() { return searchQuery; },
        set searchQuery(v) { searchQuery = v; resetPage(); },
        get selectedGenres() { return selectedGenres; },
        set selectedGenres(v) { selectedGenres = v; resetPage(); },
        get selectedPlatform() { return selectedPlatform; },
        set selectedPlatform(v) { selectedPlatform = v; resetPage(); },
        get yearQuery() { return yearQuery; },
        set yearQuery(v) { yearQuery = v; resetPage(); },
        get sortBy() { return sortBy; },
        set sortBy(v) { sortBy = v; resetPage(); },
        get sortOrder() { return sortOrder; },
        set sortOrder(v) { sortOrder = v; resetPage(); },
        get gameGenres() { return gameGenres; },
        get page() { return Math.min(page, pageCount); },
        get pageSize() { return pageSize; },
        get pageCount() { return pageCount; },
        get pagedGames() { return pagedGames; },
        setPage,
        setPageSize,
        clearFilters,
        get expandedRows() { return expandedRows; },

        loadProviders,
        loadGames,
        loadAllExecutors,
        loadGenres,
        ignoreGame,
        submitAddExecutor,
        removeExecutor,
        editGame,
        searchGameMetadata,
        identifyGame,
        fetchAvailableMedia,
        addMediaFromProvider,
        removeGameMedia,
        uploadGameMedia,
        toggleRow
    };
}

/**
 * Constructs the URL for accessing media based on its ID and the stored token
 * @param mediaId: string unique identifier for the media
 */
export function getMediaUrl(mediaId: string): string {
    if (!mediaId) return '';
    const token = localStorage.getItem('token');
    return `${BASE_URL}/api/media/${mediaId}${token ? `?token=${token}` : ''}`;
}

/**
 * Constructs the preview URL for media based on its identifier, handling different formats or custom protocols
 * @param mediaIdentifier: string identifier for the media, which can be a full URL or a protocol-relative URL
 */
export function getMediaPreviewUrl(mediaIdentifier: string): string {
    if (!mediaIdentifier) return '';
    if (mediaIdentifier.startsWith('http://') || mediaIdentifier.startsWith('https://')) {
        return mediaIdentifier;
    }
    if (mediaIdentifier.startsWith('//')) {
        return `https:${mediaIdentifier}`;
    }
    return mediaIdentifier;
}

/**
 * Extracts the YouTube video ID from a given URL, returning null if not found
 * @param url: string YouTube URL to extract the video ID from
 */
export function getYouTubeId(url: string): string | null {
    if (!url) return null;
    // Regular expression to match various YouTube URL formats and extract the video ID
    const regExp = /^.*(youtu.be\/|v\/|u\/\w\/|embed\/|watch\?v=|&v=)([^#&?]*).*/;
    const match = url.match(regExp);
    if (match && match[2].length === 11) {
        return match[2];
    }
    if (url.length === 11 && !url.includes('/') && !url.includes('.')) {
        return url;
    }
    return null;
}