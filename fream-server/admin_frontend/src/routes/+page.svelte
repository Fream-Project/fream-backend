<script lang="ts">
    /**
     * Games page, view, identify, edit and ignore games
     */
    import { platforms, ensurePlatforms } from '$lib/platforms.svelte';
    import {fetchTags, setGameTags, type Tag} from '$lib/roles.svelte';
    import {apiErrorMessage} from '$lib/permissions.svelte';
    import {onMount} from 'svelte';
    import {
        type AvailableMediaForm,
        createGameManager,
        type GameItem,
        getMediaPreviewUrl,
        getMediaUrl,
        getYouTubeId,
        type SearchResultGame
    } from '$lib/games.svelte';
    import SaveEntriesEditor from '$lib/SaveEntriesEditor.svelte';
    import {normalizeSaveEntry, type SaveEntry} from '$lib/saveEntries';
    import Pagination from '$lib/Pagination.svelte';

    let allTags = $state<Tag[]>([]);

    const gm = createGameManager();

    let isGenreFilterOpen = $state(false);
    const hasActiveFilters = $derived(
        gm.searchQuery !== '' || gm.selectedGenres.length > 0 || gm.selectedPlatform !== 'all' || gm.yearQuery !== ''
    );

    /**
     * Adds or removes a genre filter
     * @param genre: string genre name
     */
    function toggleGenreFilter(genre: string) {
        gm.selectedGenres = gm.selectedGenres.includes(genre)
            ? gm.selectedGenres.filter(g => g !== genre)
            : [...gm.selectedGenres, genre];
    }

    // Toast Notice State
    let toastNotice = $state<string | null>(null);

    /**
     * Copies text to the clipboard
     * @param text: string to copy
     */
    function copyToClipboard(text: string) {
        navigator.clipboard.writeText(text);
        toastNotice = `Copied ID: ${text}`;
        setTimeout(() => {
            if (toastNotice?.includes(text)) toastNotice = null;
        }, 2000);
    }

    // Executor Management State
    let addingExecToGame = $state<string | null>(null);
    let selectedExecToAdd = $state('');
    let isUpdatingExecutor = $state(false);

    // Identify Modal State
    let isModalOpen = $state(false);
    let modalTargetUUID = $state('');
    let modalSearchQuery = $state('');
    let selectedIdentifyProvider = $state('');
    let modalSearchResults = $state<SearchResultGame[]>([]);
    let isSearchingMetadata = $state(false);
    let isApplyingIdentify = $state(false);

    // Edit Modal State
    let isEditModalOpen = $state(false);
    let isSubmittingEdit = $state(false);
    let newGenreInput = $state('');
    let editForm = $state({
        uuid: '',
        title: '',
        description: '',
        releaseYear: '',
        saveEntries: [] as SaveEntry[],
        execPath: '',
        genres: [] as string[],
        tagIds: [] as string[],
        platformId: ''
    });
    /**
     * Path variables of all executors, a game's entry may use those of the executor the player picks
     */
    const allPathVariables = $derived(
        Object.assign({}, ...Object.values(gm.allExecutors).map((ex: any) => ex?.executionPlan?.pathVariables ?? {}))
    );

    // Media Manager Modal State
    let isMediaModalOpen = $state(false);
    let activeMediaGame = $state<GameItem | null>(null);
    let isMediaPickerOpen = $state(false);
    let mediaPickerCategory = $state<'GAME_COVER' | 'GAME_BANNER' | 'GAME_LOGO' | 'GAME_SCREENSHOT' | 'GAME_TRAILER'>('GAME_COVER');
    let selectedMediaProvider = $state<string>('');
    let customMediaProviderId = $state<string>('');
    let isFetchingProviderMedia = $state(false);
    let providerAvailableMedia = $state<AvailableMediaForm>({
        covers: [], logos: [], artworks: [], screenshots: [], trailers: []
    });
    let isAddingMedia = $state(false);

    let fileInputRef = $state<HTMLInputElement | null>(null);
    let currentUploadCategory = $state<string>('GAME_COVER');

    onMount(() => {
        gm.loadProviders();
        gm.loadGames();
        gm.loadAllExecutors();
        gm.loadGenres();
        ensurePlatforms();
        fetchTags().then((t) => (allTags = t)).catch(() => (allTags = []));
    });

    /**
     * Opens the edit modal and populates the form with the selected game's data
     * @param game: GameItem
     */
    function openEditModal(game: GameItem) {
        editForm = {
            uuid: game.uuid,
            title: game.title || '',
            description: game.description || '',
            releaseYear: game.releaseYear ? String(game.releaseYear) : '',
            saveEntries: (game.saveEntries ?? []).map(normalizeSaveEntry),
            execPath: game.execPath || '',
            genres: game.genres ? game.genres.split(',').map((g: string) => g.trim()).filter(Boolean) : [],
            tagIds: [...(game.tagIds ?? [])],
            platformId: game.platformId ?? ''
        };
        newGenreInput = '';
        isEditModalOpen = true;
    }

    /**
     * Closes the edit modal and resets the form state
     */
    function closeEditModal() {
        isEditModalOpen = false;
    }

    /**
     * Adds a new genre to the edit form if it's not empty and not already present
     */
    function addGenreToForm() {
        const g = newGenreInput.trim();
        if (g && !editForm.genres.includes(g)) {
            editForm.genres = [...editForm.genres, g];
        }
        newGenreInput = '';
    }

    /**
     * Removes a genre from the edit form's genres array
     * @param genreToRemove: string genre string to be removed from the form
     */
    function removeGenreFromForm(genreToRemove: string) {
        editForm.genres = editForm.genres.filter(g => g !== genreToRemove);
    }

    /**
     * Submits the edit form to update the games details
     * @param e: Event form submission event
     */
    async function submitEditGame(e: Event) {
        e.preventDefault();
        isSubmittingEdit = true;
        const res = await gm.editGame(editForm);
        if (res.success) {
            try {
                await setGameTags(editForm.uuid, editForm.tagIds);
            } catch (err) {
                alert(apiErrorMessage(err));
            }
            closeEditModal();
        } else if (res.error) {
            alert(res.error);
        }
        isSubmittingEdit = false;
    }

    /**
     * Handles ignoring a game by its UUID and title, prompting the user for confirmation
     * @param uuid: string unique identifier of the game to ignore
     * @param title: string title of the game to ignore, used in the confirmation prompt
     */
    async function handleIgnore(uuid: string, title: string) {
        if (!confirm(`Are you sure you want to ignore "${title}"?`)) return;
        const res = await gm.ignoreGame(uuid);
        if (!res.success && res.error) {
            alert(res.error);
        }
    }

    /**
     * Handles adding an executor to a game by its UUID, using the selected executor to add
     * @param gameUuid: string unique identifier of the game to which the executor will be added
     */
    async function handleAddExecutor(gameUuid: string) {
        isUpdatingExecutor = true;
        const res = await gm.submitAddExecutor(gameUuid, selectedExecToAdd);
        if (res.success) {
            addingExecToGame = null;
            selectedExecToAdd = '';
        } else if (res.error) {
            alert(res.error);
        }
        isUpdatingExecutor = false;
    }

    /**
     * Handles removing an executor from a game by its UUID, prompting the user for confirmation
     * @param gameUuid: string unique identifier of the game from which the executor will be removed
     * @param execUuid: string unique identifier of the executor to be removed from the game
     */
    async function handleRemoveExecutor(gameUuid: string, execUuid: string) {
        if (!confirm("Remove this Executor from the game?")) return;
        const res = await gm.removeExecutor(gameUuid, execUuid);
        if (!res.success && res.error) {
            alert(res.error);
        }
    }

    /**
     * Opens the identify modal for a specific game, pre-filling the search query with the current title
     * @param uuid: string unique identifier of the game to identify
     * @param currentTitle: string current title of the game, used to pre-fill the search query in the modal
     */
    async function openIdentifyModal(uuid: string, currentTitle: string) {
        modalTargetUUID = uuid;
        modalSearchQuery = currentTitle;
        selectedIdentifyProvider = gm.providers.find(p => p.active)?.name || gm.providers[0]?.name || '';
        isModalOpen = true;
        modalSearchResults = [];
        if (currentTitle) await searchMetadata();
    }

    /**
     * Closes the identify modal and resets the relevant state variables
     */
    function closeModal() {
        isModalOpen = false;
        modalTargetUUID = '';
        modalSearchResults = [];
    }

    /**
     * Searches for game metadata based on the current search query and selected provider, updating the modal search results
     */
    async function searchMetadata() {
        if (!modalSearchQuery.trim()) return;
        isSearchingMetadata = true;
        modalSearchResults = await gm.searchGameMetadata(modalSearchQuery, selectedIdentifyProvider);
        isSearchingMetadata = false;
    }

    /**
     * Applies the selected identification to the game with the specified UUID, using the provided IGDB ID and selected provider
     * @param igdbID: string ID from the selected provider of the game to apply the identification to
     */
    async function applyIdentify(igdbID: string) {
        isApplyingIdentify = true;
        const res = await gm.identifyGame(modalTargetUUID, igdbID, selectedIdentifyProvider);
        if (res.success) {
            closeModal();
        } else if (res.error) {
            alert(res.error);
        }
        isApplyingIdentify = false;
    }

    /**
     * Opens the media modal for a specific game
     * @param game: GameItem game for which to open the media modal
     */
    function openMediaModal(game: GameItem) {
        activeMediaGame = game;
        isMediaModalOpen = true;
    }

    /**
     * Closes the media modal and resets the active media game
     */
    function closeMediaModal() {
        isMediaModalOpen = false;
        activeMediaGame = null;
    }

    /**
     * Refreshes the active media game data by finding the updated game in the filtered games list and updating the activeMediaGame variable
     */
    function refreshActiveGameData() {
        if (!activeMediaGame) return;
        const updated = gm.filteredGames.find(g => g.uuid === activeMediaGame?.uuid);
        if (updated) {
            activeMediaGame = updated;
        }
    }

    /**
     * Removes a media item from the active media game, prompting the user for confirmation before proceeding
     * @param mediaUUID: string unique identifier of the media item to be removed
     * @param category: string category of the media item to specify which type of media is being removed
     */
    async function removeMedia(mediaUUID: string, category: string) {
        if (!activeMediaGame || !mediaUUID) return;
        if (!confirm("Are you sure you want to remove this media item?")) return;

        const res = await gm.removeGameMedia(activeMediaGame.uuid, mediaUUID, category);
        if (res.success) {
            refreshActiveGameData();
        } else if (res.error) {
            alert(res.error);
        }
    }

    /**
     * Opens the media picker for a specific category of media, setting the selected provider
     * and fetching available media if a custom provider ID is present
     * @param category: object category of media to open the picker for
     */
    async function openMediaPicker(category: 'GAME_COVER' | 'GAME_BANNER' | 'GAME_LOGO' | 'GAME_SCREENSHOT' | 'GAME_TRAILER') {
        if (!activeMediaGame) return;

        const identifiers = activeMediaGame.providerIdentifiers || [];
        if (identifiers.length > 0) {
            selectedMediaProvider = identifiers[0].providerName;
            customMediaProviderId = identifiers[0].externalId;
        } else {
            selectedMediaProvider = gm.providers.find(p => p.active)?.name || gm.providers[0]?.name || '';
            customMediaProviderId = '';
        }

        mediaPickerCategory = category;
        isMediaPickerOpen = true;

        if (customMediaProviderId) {
            await fetchMediaForSelectedProvider();
        }
    }

    /**
     * Handles changes to the selected media provider, updating the custom provider ID and fetching available media if applicable
     */
    function handleMediaProviderChange() {
        if (!activeMediaGame) return;
        const targetIdentifier = activeMediaGame.providerIdentifiers?.find(
            p => p.providerName.toLowerCase() === selectedMediaProvider.toLowerCase()
        );
        customMediaProviderId = targetIdentifier ? targetIdentifier.externalId : '';
        if (customMediaProviderId) {
            fetchMediaForSelectedProvider();
        } else {
            providerAvailableMedia = { covers: [], logos: [], artworks: [], screenshots: [], trailers: [] };
        }
    }

    /**
     * Fetches available media from the selected provider for the active media game, updating the providerAvailableMedia state
     */
    async function fetchMediaForSelectedProvider() {
        if (!activeMediaGame || !customMediaProviderId) return;
        isFetchingProviderMedia = true;
        providerAvailableMedia = await gm.fetchAvailableMedia(customMediaProviderId, selectedMediaProvider);
        isFetchingProviderMedia = false;
    }

    /**
     * Closes the media picker modal
     */
    function closeMediaPicker() {
        isMediaPickerOpen = false;
    }

    /**
     * Adds media to the active media game from the selected provider using the provided media identifier
     * @param mediaIdentifier: string identifier of the media item to be added from the provider
     */
    async function addMediaFromProvider(mediaIdentifier: string) {
        if (!activeMediaGame) return;
        isAddingMedia = true;
        const res = await gm.addMediaFromProvider(
            activeMediaGame.uuid,
            mediaIdentifier,
            mediaPickerCategory,
            selectedMediaProvider
        );
        if (res.success) {
            closeMediaPicker();
            refreshActiveGameData();
        } else if (res.error) {
            alert(res.error);
        }
        isAddingMedia = false;
    }

    /**
     * Triggers the file upload input for a specific media category, allowing the user to select a file to upload
     * @param category: string category of media for which the file upload is being triggered
     */
    function triggerFileUpload(category: string) {
        currentUploadCategory = category;
        if (fileInputRef) {
            fileInputRef.value = '';
            fileInputRef.click();
        }
    }

    /**
     * Handles the file selection event from the file input, uploading the selected file to the active media game for the specified category
     * @param e: Event file selection event triggered by the input element
     */
    async function handleFileSelected(e: Event) {
        const input = e.target as HTMLInputElement;
        if (!input.files || input.files.length === 0 || !activeMediaGame) return;

        const file = input.files[0];
        const res = await gm.uploadGameMedia(activeMediaGame.uuid, currentUploadCategory, file);
        if (res.success) {
            refreshActiveGameData();
        } else if (res.error) {
            alert(res.error);
        }
    }
</script>

<!-- Toast -->
{#if toastNotice}
    <div class="fixed bottom-5 right-5 z-70 bg-indigo-600 text-white px-4 py-2 rounded-lg shadow-2xl text-xs font-medium animate-in fade-in slide-in-from-bottom-2 duration-200">
        {toastNotice}
    </div>
{/if}

<!-- File Upload Input -->
<input type="file" bind:this={fileInputRef} onchange={handleFileSelected} class="hidden" accept="image/*,video/*" />

<!-- Genre Suggestions Datalist -->
<datalist id="genre-suggestions">
    {#each gm.availableGenres as genre}
        <option value={genre}></option>
    {/each}
</datalist>

<div class="space-y-6">
    <div class="flex flex-col md:flex-row justify-between items-start md:items-center gap-4">
        <h1 class="text-3xl font-bold text-white">Games <span class="text-base font-normal text-gray-400">({gm.filteredGames.length})</span></h1>
        <div class="w-full md:w-72 relative">
            <input
                    type="text"
                    bind:value={gm.searchQuery}
                    placeholder="Search games..."
                    class="w-full p-2 pl-4 bg-[#131f2d] border border-white/10 rounded-lg text-white placeholder-gray-500 outline-none focus:border-indigo-500 focus:ring-1 focus:ring-indigo-500 transition-all text-sm"
            />
            {#if gm.searchQuery}
                <!-- svelte-ignore a11y_consider_explicit_label -->
                <button onclick={() => gm.searchQuery = ''} class="absolute right-3 top-2.5 text-gray-400 hover:text-white">
                    <svg xmlns="http://www.w3.org/2000/svg" class="w-4 h-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
                        <path stroke-linecap="round" stroke-linejoin="round" d="M6 18L18 6M6 6l12 12" />
                    </svg>
                </button>
            {/if}
        </div>
    </div>

    <!-- Filters -->
    <div class="flex flex-wrap items-center gap-2 text-sm">
        <div class="relative">
            <button
                    type="button"
                    onclick={() => isGenreFilterOpen = !isGenreFilterOpen}
                    class="flex items-center gap-2 px-3 py-2 bg-[#131f2d] border rounded-lg text-gray-200 hover:border-indigo-500 transition-colors {gm.selectedGenres.length > 0 ? 'border-indigo-500' : 'border-white/10'}"
            >
                {gm.selectedGenres.length === 0 ? 'All genres' : `Genres (${gm.selectedGenres.length})`}
                <svg viewBox="0 0 12 12" class="w-2.5 h-2.5 transition-transform {isGenreFilterOpen ? 'rotate-180' : ''}" aria-hidden="true"><path d="M2 4l4 4 4-4" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"/></svg>
            </button>
            {#if isGenreFilterOpen}
                <!-- svelte-ignore a11y_no_static_element_interactions -->
                <div class="fixed inset-0 z-40" onclick={() => isGenreFilterOpen = false} onkeydown={(e) => e.key === 'Escape' && (isGenreFilterOpen = false)}></div>
                <div class="absolute z-50 mt-1 w-60 max-h-72 overflow-y-auto bg-[#1c2a38] border border-white/10 rounded-lg shadow-2xl p-1">
                    {#each gm.gameGenres as genre}
                        <label class="flex items-center gap-2 px-2 py-1.5 rounded hover:bg-white/5 cursor-pointer text-gray-200">
                            <input type="checkbox" class="accent-indigo-500" checked={gm.selectedGenres.includes(genre)} onchange={() => toggleGenreFilter(genre)} />
                            <span>{genre}</span>
                        </label>
                    {:else}
                        <div class="px-2 py-2 text-gray-500">No genres</div>
                    {/each}
                </div>
            {/if}
        </div>

        <select
                bind:value={gm.selectedPlatform}
                class="px-3 py-2 bg-[#131f2d] border rounded-lg text-gray-200 outline-none focus:border-indigo-500 {gm.selectedPlatform !== 'all' ? 'border-indigo-500' : 'border-white/10'}"
                aria-label="Platform"
        >
            <option value="all">All platforms</option>
            <option value="none">No platform</option>
            {#each platforms.list as p (p.id)}<option value={p.id}>{p.name}</option>{/each}
        </select>

        <input
                type="text"
                bind:value={gm.yearQuery}
                placeholder="Release year..."
                class="w-36 px-3 py-2 bg-[#131f2d] border rounded-lg text-gray-200 placeholder-gray-500 outline-none focus:border-indigo-500 {gm.yearQuery ? 'border-indigo-500' : 'border-white/10'}"
        />

        <select
                bind:value={gm.sortBy}
                class="px-3 py-2 bg-[#131f2d] border border-white/10 rounded-lg text-gray-200 outline-none focus:border-indigo-500"
                aria-label="Sort by"
        >
            <option value="title">Sort: Title (A-Z)</option>
            <option value="year">Sort: Release year</option>
        </select>

        <button
                type="button"
                onclick={() => gm.sortOrder = gm.sortOrder === 'asc' ? 'desc' : 'asc'}
                class="p-2 bg-[#131f2d] border border-white/10 rounded-lg text-gray-200 hover:border-indigo-500 transition-colors"
                title="Toggle sort direction"
                aria-label="Toggle sort direction"
        >
            {#if gm.sortOrder === 'asc'}
                <svg viewBox="0 0 16 16" class="w-4 h-4" aria-hidden="true"><path d="M8 13V3M4 7l4-4 4 4" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"/></svg>
            {:else}
                <svg viewBox="0 0 16 16" class="w-4 h-4" aria-hidden="true"><path d="M8 3v10M4 9l4 4 4-4" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"/></svg>
            {/if}
        </button>

        {#if hasActiveFilters}
            <button type="button" onclick={gm.clearFilters} class="px-3 py-2 text-gray-400 hover:text-white transition-colors">
                Clear filters
            </button>
        {/if}
    </div>

    <div class="overflow-x-auto bg-[#131f2d] rounded-lg border border-white/10 shadow-sm">
        {#if gm.filteredGames.length === 0 && !gm.isLoading}
            <div class="flex items-center justify-center py-12">
                <h2 class="text-gray-400 font-medium">{gm.games.length > 0 ? 'No games match your filters.' : 'No Games yet - Add and scan at least one Library'}</h2>
            </div>
        {:else}
            <table class="w-full text-left border-collapse table-fixed">
                <thead class="bg-[#1c2a38] text-gray-300 uppercase text-xs font-semibold">
                <tr>
                    <th class="px-6 py-4 w-auto">Name</th>
                    <th class="px-6 py-4 w-36 sm:w-44">Release Year</th>
                    <th class="px-6 py-4 text-right w-80 sm:w-96">Action</th>
                </tr>
                </thead>
                <tbody class="divide-y divide-white/10 text-white">
                {#if gm.isLoading}
                    <tr><td colspan="3" class="px-6 py-8 text-center text-gray-400">Loading Games...</td></tr>
                {:else}
                    {#each gm.pagedGames as game (game.uuid)}
                        <tr onclick={() => gm.toggleRow(game.uuid)} class="hover:bg-white/5 transition-colors cursor-pointer group">
                            <td class="px-6 py-4 font-medium flex items-center gap-3">
                                <span class="text-gray-500 group-hover:text-white transition-colors text-xs w-4 flex justify-center">
                                    <svg xmlns="http://www.w3.org/2000/svg" class="w-3.5 h-3.5 transform transition-transform {gm.expandedRows[game.uuid] ? 'rotate-90' : ''}" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
                                        <path stroke-linecap="round" stroke-linejoin="round" d="M9 5l7 7-7 7" />
                                    </svg>
                                </span>
                                {game.title}
                                <span class="w-2 h-2 rounded-full {game.identified ? 'bg-emerald-500 shadow-[0_0_8px_rgba(16,185,129,0.5)]' : 'bg-red-500 shadow-[0_0_8px_rgba(239,68,68,0.5)]'}" title={game.identified ? 'Identified' : 'Not Identified'}></span>
                            </td>
                            <td class="px-6 py-4 text-gray-300">{game.releaseYear || '-'}</td>
                            <td class="px-6 py-4 text-right">
                                <div class="flex items-center justify-end gap-3">
                                    <button
                                            onclick={(e) => { e.stopPropagation(); openMediaModal(game); }}
                                            class="text-amber-400 hover:text-amber-300 text-sm font-medium transition-colors"
                                            title="Manage images & media"
                                    >
                                        Media
                                    </button>

                                    <button
                                            onclick={(e) => { e.stopPropagation(); handleIgnore(game.uuid, game.title); }}
                                            class="text-red-400 hover:text-red-300 text-sm font-medium transition-colors"
                                            title="Ignore this folder in future scans and remove Game from DB"
                                    >
                                        Ignore
                                    </button>

                                    <button
                                            onclick={(e) => { e.stopPropagation(); openEditModal(game); }}
                                            class="text-blue-400 hover:text-blue-300 text-sm font-medium transition-colors"
                                    >
                                        Edit
                                    </button>

                                    <button
                                            onclick={(e) => { e.stopPropagation(); openIdentifyModal(game.uuid, game.title); }}
                                            class="text-emerald-400 hover:text-emerald-300 text-sm font-medium transition-colors"
                                    >
                                        Identify
                                    </button>

                                    <!-- svelte-ignore a11y_click_events_have_key_events -->
                                    <!-- svelte-ignore a11y_no_static_element_interactions -->
                                    <div class="relative group/provider" onclick={(e) => e.stopPropagation()}>
                                        <button class="text-indigo-400 hover:text-indigo-300 text-sm font-medium transition-colors flex items-center gap-1 py-1">
                                            Providers
                                            <svg xmlns="http://www.w3.org/2000/svg" class="w-3 h-3" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
                                                <path stroke-linecap="round" stroke-linejoin="round" d="M19 9l-7 7-7-7" />
                                            </svg>
                                        </button>

                                        <div class="absolute right-0 top-full pt-1 w-52 hidden group-hover/provider:block z-30 text-left">
                                            <div class="bg-[#182330] border border-white/10 rounded-lg shadow-xl py-2">
                                                {#if game.providerIdentifiers && game.providerIdentifiers.length > 0}
                                                    {#each game.providerIdentifiers as identifier}
                                                        <button
                                                                type="button"
                                                                onclick={() => copyToClipboard(identifier.externalId)}
                                                                class="w-full text-left px-3 py-1.5 hover:bg-white/10 transition-colors cursor-pointer group/item"
                                                                title="Click to copy External ID"
                                                        >
                                                            <div class="flex items-center justify-between">
                                                                <span class="font-semibold text-xs text-indigo-300">{identifier.providerName}</span>
                                                                <span class="text-[10px] text-gray-500 opacity-0 group-hover/item:opacity-100 transition-opacity">Copy</span>
                                                            </div>
                                                            <span class="text-gray-400 text-[11px] block font-mono truncate">ID: {identifier.externalId}</span>
                                                        </button>
                                                    {/each}
                                                {:else}
                                                    <div class="px-3 py-1.5 text-xs text-gray-500 italic">No providers linked</div>
                                                {/if}
                                            </div>
                                        </div>
                                    </div>

                                </div>
                            </td>
                        </tr>

                        {#if gm.expandedRows[game.uuid]}
                            <tr class="bg-[#0f1924] cursor-default" onclick={(e) => e.stopPropagation()}>
                                <td colspan="3" class="px-6 py-6 border-indigo-600">
                                    <div class="flex flex-col sm:flex-row gap-6 items-start">
                                        {#if game.coverMediaId}
                                            <div class="shrink-0 mx-auto sm:mx-0">
                                                <img src={getMediaUrl(game.coverMediaId)} alt="Cover {game.title}" class="w-36 h-48 rounded-lg shadow-2xl border border-white/10 object-cover bg-[#131f2d]"/>
                                            </div>
                                        {/if}
                                        <div class="flex-1 space-y-4 w-full">
                                            <div>
                                                <h4 class="text-xs uppercase text-gray-500 font-bold mb-1 tracking-wider">Description</h4>
                                                <p class="text-sm text-gray-300 leading-relaxed max-h-24 overflow-y-auto pr-2">{game.description || 'No description available.'}</p>
                                            </div>
                                            {#if game.rating}
                                                <div>
                                                    <h4 class="text-xs uppercase text-gray-500 font-bold mb-1 tracking-wider">Rating</h4>
                                                    <p class="text-sm text-amber-400 font-bold">{game.rating.toFixed(1)} / 100</p>
                                                </div>
                                            {/if}
                                            <div>
                                                <h4 class="text-xs uppercase text-gray-500 font-bold mb-1 tracking-wider">Genres</h4>
                                                <p class="text-sm text-gray-300 leading-relaxed max-h-24 overflow-y-auto pr-2">{game.genres || 'No genres available.'}</p>
                                            </div>
                                            <div class="grid grid-cols-1 lg:grid-cols-2 gap-4 pt-1">
                                                <div class="bg-[#131f2d] p-3 rounded border border-white/5">
                                                    <h4 class="text-xs uppercase text-gray-500 font-bold mb-2 tracking-wider">Paths & Config</h4>
                                                    <div class="space-y-1.5 text-xs font-mono">
                                                        <p><span class="text-gray-400 font-sans">Library:</span> {game.libraryName}</p>
                                                        <p><span class="text-gray-400 font-sans">Platform:</span> <span class={game.platformName ? 'text-emerald-400' : 'text-red-400/80'}>{game.platformName || 'Not set'}</span></p>
                                                        <p><span class="text-gray-400 font-sans">Save Entries:</span> <span class={game.saveEntries?.length ? 'text-emerald-400' : 'text-red-400/80'}>{game.saveEntries?.length ? game.saveEntries.map((e) => `${e.name}: ${e.path}`).join(', ') : 'Not configured'}</span></p>
                                                        <p><span class="text-gray-400 font-sans">Exec Path:</span> <span class={game.execPath ? 'text-emerald-400' : 'text-red-400/80'}>{game.execPath || 'Not configured'}</span></p>
                                                    </div>
                                                </div>

                                                <div class="bg-[#131f2d] p-3 rounded border border-white/5">
                                                    <div class="flex items-center justify-between mb-2">
                                                        <h4 class="text-xs uppercase text-gray-500 font-bold tracking-wider">Game Executors</h4>

                                                        {#if addingExecToGame !== game.uuid}
                                                            <button
                                                                    onclick={(e) => { e.stopPropagation(); addingExecToGame = game.uuid; selectedExecToAdd = ''; }}
                                                                    class="p-1 rounded bg-indigo-500/10 text-indigo-400 hover:bg-indigo-500/20 hover:text-white transition-colors"
                                                                    title="Add Executor"
                                                            >
                                                                <svg xmlns="http://www.w3.org/2000/svg" fill="none" viewBox="0 0 24 24" stroke-width="2" stroke="currentColor" class="w-3.5 h-3.5"><path stroke-linecap="round" stroke-linejoin="round" d="M12 4.5v15m7.5-7.5h-15" /></svg>
                                                            </button>
                                                        {/if}
                                                    </div>

                                                    {#if addingExecToGame === game.uuid}
                                                        <div class="mb-3 flex gap-2 animate-in fade-in zoom-in-95 duration-200">
                                                            <select
                                                                    bind:value={selectedExecToAdd}
                                                                    class="flex-1 bg-[#0f1924] border border-white/10 rounded px-2 py-1 text-xs text-white focus:outline-none focus:border-indigo-500"
                                                                    style="max-width: 80%"
                                                            >
                                                                <option value="" disabled selected>-- Select Executor --</option>
                                                                {#each Object.entries(gm.allExecutors) as [euuid, ex]}
                                                                    {#if !game.gameExecutors || !game.gameExecutors[euuid]}
                                                                        <option value={euuid}>{ex.name} ({ex.operatorName})</option>
                                                                    {/if}
                                                                {/each}
                                                            </select>
                                                            <button
                                                                    onclick={() => handleAddExecutor(game.uuid)}
                                                                    disabled={!selectedExecToAdd || isUpdatingExecutor}
                                                                    class="px-2 py-1 bg-emerald-500/20 text-emerald-400 rounded text-xs font-medium hover:bg-emerald-500/30 disabled:opacity-50"
                                                            >
                                                                Save
                                                            </button>
                                                            <!-- svelte-ignore a11y_consider_explicit_label -->
                                                            <button
                                                                    onclick={() => addingExecToGame = null}
                                                                    class="px-2 py-1 bg-gray-500/20 text-gray-400 rounded text-xs hover:bg-gray-500/30"
                                                            >
                                                                <svg xmlns="http://www.w3.org/2000/svg" class="w-3.5 h-3.5" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
                                                                    <path stroke-linecap="round" stroke-linejoin="round" d="M6 18L18 6M6 6l12 12" />
                                                                </svg>
                                                            </button>
                                                        </div>
                                                    {/if}

                                                    {#if game.gameExecutors && Object.keys(game.gameExecutors).length > 0}
                                                        <div class="flex flex-wrap gap-1.5">
                                                            {#each Object.entries(game.gameExecutors) as [execUuid, execData]}
                                                                {@const exec = execData as Record<string, any>}
                                                                <span class="pl-2 pr-1 py-1 bg-indigo-500/10 text-indigo-300 border border-indigo-500/20 rounded text-xs font-medium flex items-center gap-1.5 group/exec">
                                                                    {exec.name} <span class="text-gray-500 text-[10px]">[{exec.operatorName} | {exec.hostOs}]</span>

                                                                    <button
                                                                            onclick={(e) => { e.stopPropagation(); handleRemoveExecutor(game.uuid, execUuid); }}
                                                                            class="text-red-400/50 hover:text-red-400 hover:bg-red-400/10 p-0.5 rounded transition-all opacity-0 group-hover/exec:opacity-100"
                                                                            title="Remove from game"
                                                                    >
                                                                        <svg xmlns="http://www.w3.org/2000/svg" fill="none" viewBox="0 0 24 24" stroke-width="2" stroke="currentColor" class="w-3 h-3"><path stroke-linecap="round" stroke-linejoin="round" d="M6 18L18 6M6 6l12 12" /></svg>
                                                                    </button>
                                                                </span>
                                                            {/each}
                                                        </div>
                                                    {:else if addingExecToGame !== game.uuid}
                                                        <p class="text-xs text-gray-500 italic mt-1">No operational system executors assigned.</p>
                                                    {/if}
                                                </div>
                                            </div>
                                        </div>
                                    </div>
                                </td>
                            </tr>
                        {/if}
                    {/each}
                {/if}
                </tbody>
            </table>
            <Pagination
                    total={gm.filteredGames.length}
                    page={gm.page}
                    pageSize={gm.pageSize}
                    onPage={gm.setPage}
                    onPageSize={gm.setPageSize}
            />
        {/if}
    </div>
</div>

<!-- Media Modal -->
{#if isMediaModalOpen && activeMediaGame}
    <div class="fixed inset-0 z-50 flex items-center justify-center p-4">
        <!-- svelte-ignore a11y_consider_explicit_label -->
        <button class="absolute inset-0 w-full h-full bg-black/80 backdrop-blur-md cursor-default border-none" onclick={closeMediaModal}></button>
        <div class="bg-[#101720] relative z-10 w-full max-w-5xl rounded-2xl shadow-2xl border border-white/10 flex flex-col max-h-[92vh] overflow-hidden">

            <div class="p-6 border-b border-white/10 flex justify-between items-center bg-[#182330]">
                <div>
                    <h2 class="text-2xl font-bold text-white flex items-center gap-2">
                        Edit Images & Media
                    </h2>
                    <p class="text-xs text-gray-400 mt-1">{activeMediaGame.title}</p>
                </div>
                <!-- svelte-ignore a11y_consider_explicit_label -->
                <button onclick={closeMediaModal} class="text-gray-400 hover:text-white transition-colors">
                    <svg xmlns="http://www.w3.org/2000/svg" class="w-6 h-6" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
                        <path stroke-linecap="round" stroke-linejoin="round" d="M6 18L18 6M6 6l12 12" />
                    </svg>
                </button>
            </div>

            <div class="flex-1 overflow-y-auto p-6 space-y-8 bg-[#0b1017]">

                <div>
                    <div class="flex items-center gap-3 mb-4">
                        <h3 class="text-lg font-bold text-white tracking-wide">Main Images</h3>
                    </div>

                    <div class="space-y-6">
                        <div class="grid grid-cols-1 md:grid-cols-3 gap-6 items-center">

                            <div class="bg-[#141e2a] rounded-xl border border-white/10 overflow-hidden flex flex-col group w-full md:col-span-1">
                                <div class="aspect-2/3 relative bg-[#090d13] flex items-center justify-center overflow-hidden">
                                    {#if activeMediaGame.coverMediaId}
                                        <img src={getMediaUrl(activeMediaGame.coverMediaId)} alt="Primary Cover" class="w-full h-full object-cover" />
                                    {:else}
                                        <span class="text-xs text-gray-600 uppercase font-medium">No Cover</span>
                                    {/if}
                                </div>
                                <div class="p-3 text-center border-t border-white/5 flex-1 flex flex-col justify-between bg-[#111923]">
                                    <div>
                                        <h4 class="text-sm font-bold text-white">Primary (Cover)</h4>
                                    </div>
                                    <div class="flex items-center justify-center gap-3 mt-3 pt-2 border-t border-white/5">
                                        <button onclick={() => openMediaPicker('GAME_COVER')} class="p-2 rounded-lg bg-white/5 hover:bg-indigo-600 text-gray-300 hover:text-white transition-colors" title="Search API">
                                            <svg xmlns="http://www.w3.org/2000/svg" class="w-4 h-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
                                                <path stroke-linecap="round" stroke-linejoin="round" d="M21 21l-5.197-5.197m0 0A7.5 7.5 0 105.196 5.196a7.5 7.5 0 0010.607 10.607z" />
                                            </svg>
                                        </button>
                                        <button onclick={() => triggerFileUpload('GAME_COVER')} class="p-2 rounded-lg bg-white/5 hover:bg-emerald-600 text-gray-300 hover:text-white transition-colors" title="Upload File">
                                            <svg xmlns="http://www.w3.org/2000/svg" class="w-4 h-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
                                                <path stroke-linecap="round" stroke-linejoin="round" d="M12 4.5v15m7.5-7.5h-15" />
                                            </svg>
                                        </button>
                                        {#if activeMediaGame.coverMediaId}
                                            <button onclick={() => removeMedia(activeMediaGame?.coverMediaId || '', 'GAME_COVER')} class="p-2 rounded-lg bg-white/5 hover:bg-red-600 text-gray-300 hover:text-white transition-colors" title="Delete">
                                                <svg xmlns="http://www.w3.org/2000/svg" class="w-4 h-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
                                                    <path stroke-linecap="round" stroke-linejoin="round" d="M14.74 9l-.346 9m-4.788 0L9.26 9m9.968-3.21c.342.052.682.107 1.022.166m-1.022-.165L18.16 19.673a2.25 2.25 0 01-2.244 2.077H8.084a2.25 2.25 0 01-2.244-2.077L4.772 5.79m14.456 0a48.108 48.108 0 00-3.478-.397m-12 .562c.34-.059.68-.114 1.022-.165m0 0a48.11 48.11 0 013.478-.397m7.5 0v-.916c0-1.18-.91-2.164-2.09-2.201a51.964 51.964 0 00-3.32 0c-1.18.037-2.09 1.022-2.09 2.201v.916m7.5 0a48.667 48.667 0 00-7.5 0" />
                                                </svg>
                                            </button>
                                        {/if}
                                    </div>
                                </div>
                            </div>

                            <div class="bg-[#141e2a] rounded-xl border border-white/10 overflow-hidden flex flex-col group w-full md:col-span-2">
                                <div class="aspect-5/2 relative bg-[#090d13] flex items-center justify-center p-6 overflow-hidden">
                                    {#if activeMediaGame.logoMediaId}
                                        <img src={getMediaUrl(activeMediaGame.logoMediaId)} alt="Logo" class="w-full h-full object-contain" />
                                    {:else}
                                        <span class="text-xs text-gray-600 uppercase font-medium">No Logo</span>
                                    {/if}
                                </div>
                                <div class="p-3 text-center border-t border-white/5 flex-1 flex flex-col justify-between bg-[#111923]">
                                    <div>
                                        <h4 class="text-sm font-bold text-white">Logo</h4>
                                    </div>
                                    <div class="flex items-center justify-center gap-3 mt-3 pt-2 border-t border-white/5">
                                        <button onclick={() => openMediaPicker('GAME_LOGO')} class="p-2 rounded-lg bg-white/5 hover:bg-indigo-600 text-gray-300 hover:text-white transition-colors" title="Search API">
                                            <svg xmlns="http://www.w3.org/2000/svg" class="w-4 h-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
                                                <path stroke-linecap="round" stroke-linejoin="round" d="M21 21l-5.197-5.197m0 0A7.5 7.5 0 105.196 5.196a7.5 7.5 0 0010.607 10.607z" />
                                            </svg>
                                        </button>
                                        <button onclick={() => triggerFileUpload('GAME_LOGO')} class="p-2 rounded-lg bg-white/5 hover:bg-emerald-600 text-gray-300 hover:text-white transition-colors" title="Upload File">
                                            <svg xmlns="http://www.w3.org/2000/svg" class="w-4 h-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
                                                <path stroke-linecap="round" stroke-linejoin="round" d="M12 4.5v15m7.5-7.5h-15" />
                                            </svg>
                                        </button>
                                        {#if activeMediaGame.logoMediaId}
                                            <button onclick={() => removeMedia(activeMediaGame?.logoMediaId || '', 'GAME_LOGO')} class="p-2 rounded-lg bg-white/5 hover:bg-red-600 text-gray-300 hover:text-white transition-colors" title="Delete">
                                                <svg xmlns="http://www.w3.org/2000/svg" class="w-4 h-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
                                                    <path stroke-linecap="round" stroke-linejoin="round" d="M14.74 9l-.346 9m-4.788 0L9.26 9m9.968-3.21c.342.052.682.107 1.022.166m-1.022-.165L18.16 19.673a2.25 2.25 0 01-2.244 2.077H8.084a2.25 2.25 0 01-2.244-2.077L4.772 5.79m14.456 0a48.108 48.108 0 00-3.478-.397m-12 .562c.34-.059.68-.114 1.022-.165m0 0a48.11 48.11 0 013.478-.397m7.5 0v-.916c0-1.18-.91-2.164-2.09-2.201a51.964 51.964 0 00-3.32 0c-1.18.037-2.09 1.022-2.09 2.201v.916m7.5 0a48.667 48.667 0 00-7.5 0" />
                                                </svg>
                                            </button>
                                        {/if}
                                    </div>
                                </div>
                            </div>

                        </div>

                        <div class="bg-[#141e2a] rounded-xl border border-white/10 overflow-hidden flex flex-col group w-full">
                            <div class="aspect-video relative bg-[#090d13] flex items-center justify-center overflow-hidden">
                                {#if activeMediaGame.bannerMediaId}
                                    <img src={getMediaUrl(activeMediaGame.bannerMediaId)} alt="Banner" class="w-full h-full object-cover" />
                                {:else}
                                    <span class="text-xs text-gray-600 uppercase font-medium">No Banner</span>
                                {/if}
                            </div>
                            <div class="p-3 text-center border-t border-white/5 flex-1 flex flex-col justify-between bg-[#111923]">
                                <div>
                                    <h4 class="text-sm font-bold text-white">Banner / Artwork</h4>
                                </div>
                                <div class="flex items-center justify-center gap-3 mt-3 pt-2 border-t border-white/5">
                                    <button onclick={() => openMediaPicker('GAME_BANNER')} class="p-2 rounded-lg bg-white/5 hover:bg-indigo-600 text-gray-300 hover:text-white transition-colors" title="Search API">
                                        <svg xmlns="http://www.w3.org/2000/svg" class="w-4 h-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
                                            <path stroke-linecap="round" stroke-linejoin="round" d="M21 21l-5.197-5.197m0 0A7.5 7.5 0 105.196 5.196a7.5 7.5 0 0010.607 10.607z" />
                                        </svg>
                                    </button>
                                    <button onclick={() => triggerFileUpload('GAME_BANNER')} class="p-2 rounded-lg bg-white/5 hover:bg-emerald-600 text-gray-300 hover:text-white transition-colors" title="Upload File">
                                        <svg xmlns="http://www.w3.org/2000/svg" class="w-4 h-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
                                            <path stroke-linecap="round" stroke-linejoin="round" d="M12 4.5v15m7.5-7.5h-15" />
                                        </svg>
                                    </button>
                                    {#if activeMediaGame.bannerMediaId}
                                        <button onclick={() => removeMedia(activeMediaGame?.bannerMediaId || '', 'GAME_BANNER')} class="p-2 rounded-lg bg-white/5 hover:bg-red-600 text-gray-300 hover:text-white transition-colors" title="Delete">
                                            <svg xmlns="http://www.w3.org/2000/svg" class="w-4 h-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
                                                <path stroke-linecap="round" stroke-linejoin="round" d="M14.74 9l-.346 9m-4.788 0L9.26 9m9.968-3.21c.342.052.682.107 1.022.166m-1.022-.165L18.16 19.673a2.25 2.25 0 01-2.244 2.077H8.084a2.25 2.25 0 01-2.244-2.077L4.772 5.79m14.456 0a48.108 48.108 0 00-3.478-.397m-12 .562c.34-.059.68-.114 1.022-.165m0 0a48.11 48.11 0 013.478-.397m7.5 0v-.916c0-1.18-.91-2.164-2.09-2.201a51.964 51.964 0 00-3.32 0c-1.18.037-2.09 1.022-2.09 2.201v.916m7.5 0a48.667 48.667 0 00-7.5 0" />
                                            </svg>
                                        </button>
                                    {/if}
                                </div>
                            </div>
                        </div>
                    </div>
                </div>

                <div class="pt-4 border-t border-white/10">
                    <div class="flex items-center justify-between mb-4">
                        <div class="flex items-center gap-3">
                            <h3 class="text-lg font-bold text-white tracking-wide">Screenshots</h3>
                            <span class="text-xs text-gray-400 bg-white/5 px-2 py-0.5 rounded-full">{activeMediaGame.screenshotMediaIds?.length || 0}</span>
                        </div>
                        <div class="flex gap-2">
                            <button onclick={() => openMediaPicker('GAME_SCREENSHOT')} class="px-3 py-1.5 rounded-lg bg-white/5 hover:bg-indigo-600 text-gray-300 hover:text-white text-xs font-medium flex items-center gap-1.5 transition-colors">
                                <svg xmlns="http://www.w3.org/2000/svg" class="w-3.5 h-3.5" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
                                    <path stroke-linecap="round" stroke-linejoin="round" d="M21 21l-5.197-5.197m0 0A7.5 7.5 0 105.196 5.196a7.5 7.5 0 0010.607 10.607z" />
                                </svg>
                                Search
                            </button>
                            <button onclick={() => triggerFileUpload('GAME_SCREENSHOT')} class="px-3 py-1.5 rounded-lg bg-white/5 hover:bg-emerald-600 text-gray-300 hover:text-white text-xs font-medium flex items-center gap-1.5 transition-colors">
                                <svg xmlns="http://www.w3.org/2000/svg" class="w-3.5 h-3.5" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
                                    <path stroke-linecap="round" stroke-linejoin="round" d="M12 4.5v15m7.5-7.5h-15" />
                                </svg>
                                Upload
                            </button>
                        </div>
                    </div>

                    {#if !activeMediaGame.screenshotMediaIds || activeMediaGame.screenshotMediaIds.length === 0}
                        <div class="p-8 text-center bg-[#141e2a]/50 rounded-xl border border-dashed border-white/10 text-gray-500 text-sm">
                            No screenshots available.
                        </div>
                    {:else}
                        <div class="grid grid-cols-1 sm:grid-cols-2 md:grid-cols-3 lg:grid-cols-4 gap-4">
                            {#each activeMediaGame.screenshotMediaIds as screenshotId}
                                <div class="bg-[#141e2a] rounded-xl border border-white/10 overflow-hidden group relative">
                                    <div class="aspect-video relative bg-[#090d13]">
                                        <img src={getMediaUrl(screenshotId)} alt="Screenshot" class="w-full h-full object-cover" />
                                        <div class="absolute inset-0 bg-black/60 opacity-0 group-hover:opacity-100 transition-opacity flex items-center justify-center">
                                            <button onclick={() => removeMedia(screenshotId, 'GAME_SCREENSHOT')} class="p-2.5 rounded-full bg-red-600 text-white shadow-lg hover:scale-110 transition-transform" title="Delete">
                                                <svg xmlns="http://www.w3.org/2000/svg" class="w-4 h-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
                                                    <path stroke-linecap="round" stroke-linejoin="round" d="M14.74 9l-.346 9m-4.788 0L9.26 9m9.968-3.21c.342.052.682.107 1.022.166m-1.022-.165L18.16 19.673a2.25 2.25 0 01-2.244 2.077H8.084a2.25 2.25 0 01-2.244-2.077L4.772 5.79m14.456 0a48.108 48.108 0 00-3.478-.397m-12 .562c.34-.059.68-.114 1.022-.165m0 0a48.11 48.11 0 013.478-.397m7.5 0v-.916c0-1.18-.91-2.164-2.09-2.201a51.964 51.964 0 00-3.32 0c-1.18.037-2.09 1.022-2.09 2.201v.916m7.5 0a48.667 48.667 0 00-7.5 0" />
                                                </svg>
                                            </button>
                                        </div>
                                    </div>
                                </div>
                            {/each}
                        </div>
                    {/if}
                </div>

                <div class="pt-4 border-t border-white/10">
                    <div class="flex items-center justify-between mb-4">
                        <div class="flex items-center gap-3">
                            <h3 class="text-lg font-bold text-white tracking-wide">Trailers</h3>
                            <span class="text-xs text-gray-400 bg-white/5 px-2 py-0.5 rounded-full">{activeMediaGame.trailerMediaIds?.length || 0}</span>
                        </div>
                        <div class="flex gap-2">
                            <button onclick={() => openMediaPicker('GAME_TRAILER')} class="px-3 py-1.5 rounded-lg bg-white/5 hover:bg-indigo-600 text-gray-300 hover:text-white text-xs font-medium flex items-center gap-1.5 transition-colors">
                                <svg xmlns="http://www.w3.org/2000/svg" class="w-3.5 h-3.5" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
                                    <path stroke-linecap="round" stroke-linejoin="round" d="M21 21l-5.197-5.197m0 0A7.5 7.5 0 105.196 5.196a7.5 7.5 0 0010.607 10.607z" />
                                </svg>
                                Search
                            </button>
                            <button onclick={() => triggerFileUpload('GAME_TRAILER')} class="px-3 py-1.5 rounded-lg bg-white/5 hover:bg-emerald-600 text-gray-300 hover:text-white text-xs font-medium flex items-center gap-1.5 transition-colors">
                                <svg xmlns="http://www.w3.org/2000/svg" class="w-3.5 h-3.5" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
                                    <path stroke-linecap="round" stroke-linejoin="round" d="M12 4.5v15m7.5-7.5h-15" />
                                </svg>
                                Upload
                            </button>
                        </div>
                    </div>

                    {#if !activeMediaGame.trailerMediaIds || activeMediaGame.trailerMediaIds.length === 0}
                        <div class="p-8 text-center bg-[#141e2a]/50 rounded-xl border border-dashed border-white/10 text-gray-500 text-sm">
                            No trailers available.
                        </div>
                    {:else}
                        <div class="grid grid-cols-1 sm:grid-cols-2 md:grid-cols-3 gap-4">
                            {#each activeMediaGame.trailerMediaIds as trailerId}
                                <div class="bg-[#141e2a] rounded-xl border border-white/10 overflow-hidden group relative">
                                    <div class="aspect-video relative bg-[#090d13] flex items-center justify-center">
                                        <!-- svelte-ignore a11y_media_has_caption -->
                                        <video src={getMediaUrl(trailerId)} controls class="w-full h-full object-cover"></video>
                                        <button onclick={() => removeMedia(trailerId, 'GAME_TRAILER')} class="absolute top-2 right-2 p-2 rounded-full bg-red-600/80 hover:bg-red-600 text-white shadow-lg transition-colors" title="Delete">
                                            <svg xmlns="http://www.w3.org/2000/svg" class="w-4 h-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
                                                <path stroke-linecap="round" stroke-linejoin="round" d="M14.74 9l-.346 9m-4.788 0L9.26 9m9.968-3.21c.342.052.682.107 1.022.166m-1.022-.165L18.16 19.673a2.25 2.25 0 01-2.244 2.077H8.084a2.25 2.25 0 01-2.244-2.077L4.772 5.79m14.456 0a48.108 48.108 0 00-3.478-.397m-12 .562c.34-.059.68-.114 1.022-.165m0 0a48.11 48.11 0 013.478-.397m7.5 0v-.916c0-1.18-.91-2.164-2.09-2.201a51.964 51.964 0 00-3.32 0c-1.18.037-2.09 1.022-2.09 2.201v.916m7.5 0a48.667 48.667 0 00-7.5 0" />
                                            </svg>
                                        </button>
                                    </div>
                                </div>
                            {/each}
                        </div>
                    {/if}
                </div>

            </div>

            <div class="p-5 border-t border-white/10 flex justify-end bg-[#182330]">
                <button onclick={closeMediaModal} class="bg-indigo-600 hover:bg-indigo-500 text-white px-6 py-2 rounded-xl text-sm font-medium transition-colors">
                    Done
                </button>
            </div>
        </div>
    </div>
{/if}

<!-- Media Picker Modal -->
{#if isMediaPickerOpen}
    <div class="fixed inset-0 z-60 flex items-center justify-center p-4 bg-black/80 backdrop-blur-md">
        <div class="bg-[#131f2d] w-full max-w-5xl rounded-2xl shadow-2xl border border-white/10 flex flex-col max-h-[88vh] overflow-hidden">

            <div class="p-5 border-b border-white/10 flex justify-between items-center bg-[#1c2a38]">
                <div class="flex items-center gap-4">
                    <h3 class="text-xl font-bold text-white">Select Media Provider</h3>
                    <select
                            bind:value={selectedMediaProvider}
                            onchange={handleMediaProviderChange}
                            class="bg-[#0f1924] border border-white/10 text-white text-xs rounded px-2.5 py-1.5 outline-none focus:border-indigo-500 font-medium"
                    >
                        {#each gm.providers as prov}
                            <option value={prov.name}>{prov.name} {prov.active ? '(Default)' : ''}</option>
                        {/each}
                    </select>
                </div>

                <button onclick={closeMediaPicker} class="text-gray-400 hover:text-white transition-colors" aria-label="Close">
                    <svg xmlns="http://www.w3.org/2000/svg" class="w-5 h-5" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
                        <path stroke-linecap="round" stroke-linejoin="round" d="M6 18L18 6M6 6l12 12" />
                    </svg>
                </button>
            </div>

            <div class="p-4 border-b border-white/5 bg-[#0f1924] flex gap-3 items-center">
                <span class="text-xs text-gray-400">Provider External Game ID:</span>
                <input
                        type="text"
                        bind:value={customMediaProviderId}
                        placeholder="e.g. 110248"
                        class="flex-1 bg-[#131f2d] border border-white/10 text-white text-xs rounded px-3 py-1.5 font-mono outline-none focus:border-indigo-500"
                />
                <button
                        onclick={fetchMediaForSelectedProvider}
                        disabled={!customMediaProviderId || isFetchingProviderMedia}
                        class="px-4 py-1.5 bg-indigo-600 hover:bg-indigo-500 disabled:opacity-50 text-white text-xs rounded font-medium transition-colors"
                >
                    Fetch
                </button>
            </div>

            <div class="flex-1 overflow-y-auto p-6 bg-[#0f1924]">
                {#if isFetchingProviderMedia}
                    <div class="text-center py-16 text-gray-400 animate-pulse font-medium">Fetching available media from {selectedMediaProvider}...</div>
                {:else}
                    {@const list = mediaPickerCategory === 'GAME_COVER' ? providerAvailableMedia.covers :
                        mediaPickerCategory === 'GAME_LOGO' ? (providerAvailableMedia.logos || []) :
                            mediaPickerCategory === 'GAME_BANNER' ? providerAvailableMedia.artworks :
                                mediaPickerCategory === 'GAME_SCREENSHOT' ? providerAvailableMedia.screenshots :
                                    providerAvailableMedia.trailers}

                    {#if list.length === 0}
                        <div class="text-center py-16 text-gray-500">
                            {#if !customMediaProviderId}
                                Please select or enter a Provider ID to fetch available media.
                            {:else}
                                No media found in this category for this game.
                            {/if}
                        </div>
                    {:else}
                        <div class={mediaPickerCategory === 'GAME_TRAILER'
                            ? "grid grid-cols-1 md:grid-cols-2 gap-6"
                            : "grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 gap-4"}>

                            {#each list as item}
                                <div class="bg-[#131f2d] rounded-xl border border-white/10 overflow-hidden group flex flex-col justify-between shadow-lg">
                                    <div class="aspect-video bg-black/60 overflow-hidden relative flex items-center justify-center">
                                        {#if getYouTubeId(item)}
                                            <iframe
                                                    src={`https://www.youtube-nocookie.com/embed/${getYouTubeId(item)}`}
                                                    title="YouTube Trailer Preview"
                                                    class="w-full h-full border-0"
                                                    allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture"
                                                    allowfullscreen
                                            ></iframe>
                                        {:else if mediaPickerCategory === 'GAME_TRAILER'}
                                            <!-- svelte-ignore a11y_media_has_caption -->
                                            <video src={getMediaPreviewUrl(item)} controls class="w-full h-full object-cover"></video>
                                        {:else}
                                            <img src={getMediaPreviewUrl(item)} alt="Preview" class="w-full h-full object-contain p-2" />
                                        {/if}
                                    </div>

                                    <div class="p-3 bg-[#131f2d]">
                                        <button
                                                onclick={() => addMediaFromProvider(item)}
                                                disabled={isAddingMedia}
                                                class="w-full py-2.5 bg-indigo-600 hover:bg-indigo-500 disabled:opacity-50 text-white rounded-lg text-xs font-bold transition-colors flex items-center justify-center gap-2"
                                        >
                                            {#if isAddingMedia}
                                                <svg class="animate-spin h-3.5 w-3.5 text-white" xmlns="http://www.w3.org/2000/svg" fill="none" viewBox="0 0 24 24">
                                                    <circle class="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" stroke-width="4"></circle>
                                                    <path class="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8V0C5.373 0 0 5.373 0 12h4zm2 5.291A7.962 7.962 0 014 12H0c0 3.042 1.135 5.824 3 7.938l3-2.647z"></path>
                                                </svg>
                                                Downloading Video...
                                            {:else}
                                                Add to Game
                                            {/if}
                                        </button>
                                    </div>
                                </div>
                            {/each}
                        </div>
                    {/if}
                {/if}
            </div>

        </div>
    </div>
{/if}

<!-- Identify Game Modal -->
{#if isModalOpen}
    <div class="fixed inset-0 z-50 flex items-center justify-center p-4">
        <button class="absolute inset-0 w-full h-full bg-black/60 backdrop-blur-sm cursor-default border-none" onclick={closeModal} onkeydown={(e) => { if (e.key === 'Escape') closeModal(); }} aria-label="Close Modal"></button>
        <div class="bg-[#131f2d] relative z-10 w-full max-w-2xl rounded-xl shadow-2xl border border-white/10 flex flex-col max-h-[85vh] overflow-hidden" role="dialog" aria-modal="true" tabindex="-1">
            <div class="p-6 border-b border-white/10 flex justify-between items-center bg-[#1c2a38]">
                <h2 class="text-xl font-bold text-white">Identify Game</h2>
                <!-- svelte-ignore a11y_consider_explicit_label -->
                <button onclick={closeModal} class="text-gray-400 hover:text-white transition-colors">
                    <svg xmlns="http://www.w3.org/2000/svg" class="w-5 h-5" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
                        <path stroke-linecap="round" stroke-linejoin="round" d="M6 18L18 6M6 6l12 12" />
                    </svg>
                </button>
            </div>

            <div class="p-6 border-b border-white/5 bg-[#0f1924] space-y-4">
                <div class="flex items-center gap-3">
                    <span class="text-sm font-medium text-gray-300">Provider:</span>
                    <select
                            bind:value={selectedIdentifyProvider}
                            onchange={searchMetadata}
                            class="bg-[#131f2d] border border-white/10 text-white text-sm rounded-lg px-3 py-2 outline-none focus:border-indigo-500 font-medium"
                    >
                        {#each gm.providers as prov}
                            <option value={prov.name}>{prov.name} {prov.active ? '(Default)' : ''}</option>
                        {/each}
                    </select>
                </div>

                <form class="flex gap-4" onsubmit={(e) => { e.preventDefault(); searchMetadata(); }}>
                    <input type="text" bind:value={modalSearchQuery} placeholder="Type game name..." class="flex-1 p-3 bg-[#131f2d] border border-white/10 rounded-lg text-white placeholder-gray-500 outline-none focus:border-indigo-500 focus:ring-1 focus:ring-indigo-500 transition-all" />
                    <button type="submit" disabled={isSearchingMetadata} class="bg-indigo-600 hover:bg-indigo-700 disabled:bg-indigo-600/50 text-white px-6 py-3 rounded-lg font-medium transition-colors">
                        {isSearchingMetadata ? 'Searching...' : 'Search'}
                    </button>
                </form>
            </div>

            <div class="flex-1 overflow-y-auto p-4 space-y-2">
                {#if isSearchingMetadata}
                    <div class="text-center py-10 text-gray-400 font-medium animate-pulse">Searching metadata...</div>
                {:else if modalSearchResults.length === 0}
                    <div class="text-center py-10 text-gray-500">No results found.</div>
                {:else}
                    {#each modalSearchResults as result}
                        <div class="flex items-center justify-between p-3 rounded-lg hover:bg-white/5 border border-transparent hover:border-white/10 transition-all group">
                            <div class="flex items-center gap-4">
                                {#if result.coverUrl || result.cover_id}
                                    <img src={result.coverUrl || getMediaPreviewUrl(result.cover_id)} alt="Cover" class="w-12 h-16 rounded object-cover shadow bg-black/50" />
                                {:else}
                                    <div class="w-12 h-16 rounded bg-white/5 flex items-center justify-center text-xs text-gray-600">No Image</div>
                                {/if}
                                <div>
                                    <h3 class="text-white font-bold text-lg group-hover:text-indigo-300 transition-colors">{result.name}</h3>
                                    <p class="text-gray-400 text-sm">{result.year ? result.year : 'Unknown Year'}</p>
                                </div>
                            </div>
                            <button onclick={() => applyIdentify(result.igdbID)} disabled={isApplyingIdentify} class="bg-white/10 hover:bg-emerald-500/20 text-emerald-400 px-4 py-2 rounded-md font-medium text-sm transition-colors border border-transparent hover:border-emerald-500/30 disabled:opacity-50">
                                {isApplyingIdentify ? 'Wait...' : 'Match'}
                            </button>
                        </div>
                    {/each}
                {/if}
            </div>
        </div>
    </div>
{/if}

<!-- Edit Game Modal -->
{#if isEditModalOpen}
    <div class="fixed inset-0 z-50 flex items-center justify-center p-4">
        <button class="absolute inset-0 w-full h-full bg-black/60 backdrop-blur-sm cursor-default border-none" onclick={closeEditModal} onkeydown={(e) => { if (e.key === 'Escape') closeEditModal(); }} aria-label="Close Modal"></button>
        <div class="bg-[#131f2d] relative z-10 w-full max-w-2xl rounded-xl shadow-2xl border border-white/10 flex flex-col max-h-[90vh] overflow-hidden" role="dialog" aria-modal="true" tabindex="-1">
            <div class="p-5 border-b border-white/10 flex justify-between items-center bg-[#1c2a38]">
                <h2 class="text-xl font-bold text-white">Edit Game</h2>
                <!-- svelte-ignore a11y_consider_explicit_label -->
                <button onclick={closeEditModal} class="text-gray-400 hover:text-white transition-colors">
                    <svg xmlns="http://www.w3.org/2000/svg" class="w-5 h-5" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
                        <path stroke-linecap="round" stroke-linejoin="round" d="M6 18L18 6M6 6l12 12" />
                    </svg>
                </button>
            </div>

            <div class="flex-1 overflow-y-auto p-6 bg-[#0f1924]">
                <form id="editForm" onsubmit={submitEditGame} class="space-y-5">

                    <div class="grid grid-cols-1 md:grid-cols-2 gap-5">
                        <div>
                            <label for="edit-title" class="block text-sm font-medium text-gray-300 mb-1.5">Title</label>
                            <input id="edit-title" type="text" bind:value={editForm.title} class="w-full p-2.5 bg-[#131f2d] border border-white/10 rounded-lg text-white outline-none focus:border-indigo-500 transition-all text-sm"/>
                        </div>
                        <div>
                            <label for="edit-releaseYear" class="block text-sm font-medium text-gray-300 mb-1.5">Release Year</label>
                            <input id="edit-releaseYear" type="number" bind:value={editForm.releaseYear} class="w-full p-2.5 bg-[#131f2d] border border-white/10 rounded-lg text-white outline-none focus:border-indigo-500 transition-all text-sm"/>
                        </div>
                    </div>

                    <div>
                        <label for="edit-description" class="block text-sm font-medium text-gray-300 mb-1.5">Description</label>
                        <textarea id="edit-description" bind:value={editForm.description} rows="3" class="w-full p-2.5 bg-[#131f2d] border border-white/10 rounded-lg text-white outline-none focus:border-indigo-500 transition-all text-sm resize-y"></textarea>
                    </div>

                    <div>
                        <label for="edit-platform" class="block text-sm font-medium text-gray-300 mb-1.5">Platform</label>
                        <select id="edit-platform" bind:value={editForm.platformId} class="w-full p-2.5 bg-[#131f2d] border border-white/10 rounded-lg text-white outline-none focus:border-indigo-500 transition-all text-sm">
                            <option value="">None</option>
                            {#each platforms.list as p (p.id)}<option value={p.id}>{p.name}</option>{/each}
                        </select>
                        <p class="text-xs text-gray-500 mt-1">Where the game runs natively, for example Windows or a console.</p>
                    </div>

                    <div>
                        <label for="edit-execPath" class="block text-sm font-medium text-gray-300 mb-1.5">Exec Path</label>
                        <input id="edit-execPath" type="text" bind:value={editForm.execPath} placeholder="game.exe" class="w-full p-2.5 bg-[#131f2d] border border-white/10 rounded-lg text-white outline-none focus:border-indigo-500 transition-all text-sm font-mono"/>
                    </div>

                    <div class="pt-2 border-t border-white/5">
                        <span class="block text-sm font-medium text-gray-300 mb-2">Save Entries</span>
                        <p class="text-xs text-gray-500 mb-2">
                            Places of this game synchronised with the cloud. An executor's plan can add to or replace them.
                        </p>
                        <SaveEntriesEditor bind:entries={editForm.saveEntries} allowGlobal={false} variables={allPathVariables} variablesOrigin="an executor plan" />
                    </div>

                    <div class="pt-2 border-t border-white/5">
                        <label for="edit-genres" class="block text-sm font-medium text-gray-300 mb-2">Genres</label>

                        <div class="flex gap-2 mb-3">
                            <input
                                    id="edit-genres"
                                    type="text"
                                    list="genre-suggestions"
                                    bind:value={newGenreInput}
                                    onkeydown={(e) => { if (e.key === 'Enter') { e.preventDefault(); addGenreToForm(); } }}
                                    placeholder="Add genre (e.g. RPG)"
                                    class="flex-1 p-2 bg-[#131f2d] border border-white/10 rounded-lg text-white outline-none focus:border-indigo-500 transition-all text-sm"
                            />
                            <button type="button" onclick={addGenreToForm} class="px-4 py-2 bg-indigo-600 hover:bg-indigo-500 text-white rounded-lg text-sm font-medium transition-colors">
                                Add
                            </button>
                        </div>

                        <div class="flex flex-wrap gap-2">
                            {#if editForm.genres.length === 0}
                                <span class="text-sm text-gray-500 italic">No genres added.</span>
                            {:else}
                                {#each editForm.genres as genre}
                                    <span class="px-2.5 py-1 bg-white/5 border border-white/10 rounded-md text-sm text-gray-300 flex items-center gap-2 group">
                                        {genre}
                                        <!-- svelte-ignore a11y_consider_explicit_label -->
                                        <button
                                                type="button"
                                                onclick={() => removeGenreFromForm(genre)}
                                                class="text-gray-500 hover:text-red-400 focus:outline-none transition-colors"
                                        >
                                            <svg xmlns="http://www.w3.org/2000/svg" class="w-3.5 h-3.5" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
                                                <path stroke-linecap="round" stroke-linejoin="round" d="M6 18L18 6M6 6l12 12" />
                                            </svg>
                                        </button>
                                    </span>
                                {/each}
                            {/if}
                        </div>
                    </div>

                    <div>
                        <span class="block text-sm font-medium text-gray-300 mb-1.5">Tags</span>
                        {#if allTags.length === 0}
                            <p class="text-sm text-gray-500 italic">No tags yet (create them on the Roles page).</p>
                        {:else}
                            <div class="flex flex-wrap gap-2">
                                {#each allTags as tag (tag.id)}
                                    {@const on = editForm.tagIds.includes(tag.id)}
                                    <label class="flex items-center gap-2 px-2.5 py-1 rounded-md border text-sm cursor-pointer {on ? 'border-indigo-500/50 bg-indigo-500/10 text-white' : 'border-white/10 text-gray-300'}">
                                        <input type="checkbox" checked={on} onchange={(e) => {
                                            const checked = (e.currentTarget as HTMLInputElement).checked;
                                            editForm.tagIds = checked ? [...editForm.tagIds, tag.id] : editForm.tagIds.filter((t) => t !== tag.id);
                                        }} />
                                        {tag.name}
                                    </label>
                                {/each}
                            </div>
                        {/if}
                    </div>

                </form>
            </div>

            <div class="p-5 border-t border-white/10 flex justify-end gap-3 bg-[#1c2a38]">
                <button type="button" onclick={closeEditModal} class="px-5 py-2 text-sm font-medium text-gray-400 hover:text-white transition-colors">
                    Cancel
                </button>
                <button type="submit" form="editForm" disabled={isSubmittingEdit} class="bg-indigo-600 hover:bg-indigo-500 disabled:bg-indigo-600/50 text-white px-6 py-2 rounded-lg text-sm font-medium transition-colors">
                    {isSubmittingEdit ? 'Saving...' : 'Save Changes'}
                </button>
            </div>
        </div>
    </div>
{/if}