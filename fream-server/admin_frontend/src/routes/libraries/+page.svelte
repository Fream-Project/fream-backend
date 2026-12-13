<script lang="ts">
    /**
     * Libraries page, view, add, scan and delete libraries
     */
    import { platforms, ensurePlatforms, platformName } from '$lib/platforms.svelte';
    import {onMount} from 'svelte';
    import {createLibraryManager, type Library} from '$lib/libraries.svelte';

    const lm = createLibraryManager();

    let isAddModalOpen = $state(false);
    let newName = $state('');
    let newPath = $state('');
    let newPlatform = $state('');
    let isAdding = $state(false);

    let isManageModalOpen = $state(false);
    let selectedLibUUID = $state('');
    let editName = $state('');
    let editPath = $state('');
    let originalPath = $state('');
    let editPlatform = $state('');
    let isUpdating = $state(false);

    onMount(() => {
        lm.fetchLibraries();
        ensurePlatforms();
    });

    /**
     * Closes the "Add New Library" modal and resets the input fields
     */
    function closeAddModal() {
        isAddModalOpen = false;
        newName = '';
        newPath = '';
        newPlatform = '';
    }

    /**
     * Handles the submission of the "Add New Library" form
     * @param e: Event Event object from the form submission
     */
    async function handleAddLibrary(e: Event) {
        e.preventDefault();
        isAdding = true;

        const res = await lm.addLibrary(newName, newPath, newPlatform);
        if (res.success) {
            closeAddModal();
        } else if (res.error) {
            alert(res.error);
        }

        isAdding = false;
    }

    /**
     * Opens the "Manage Library" modal and populates it with the selected library's details
     * @param lib: Library library to manage
     */
    async function openManageModal(lib: Library) {
        selectedLibUUID = lib.uuid;
        editName = lib.name;
        editPath = lib.folderPath;
        editPlatform = lib.defaultPlatformId ?? '';
        originalPath = lib.folderPath;
        isManageModalOpen = true;
        await lm.fetchLibraryDetails(lib.uuid);
    }

    /**
     * Closes the "Manage Library" modal
     */
    function closeManageModal() {
        isManageModalOpen = false;
    }

    /**
     * Handles the update of a library's configuration
     */
    async function handleUpdateLibrary() {
        if (editPath !== originalPath) {
            if (!confirm("WARNING: Changing the path will remove games from deleted paths and require a full rescan. Do you want to proceed?")) {
                return;
            }
        }

        isUpdating = true;
        const res = await lm.updateLibrary(selectedLibUUID, editName, editPath, editPlatform);
        if (res.success) {
            closeManageModal();
        } else if (res.error) {
            alert(res.error);
        }
        isUpdating = false;
    }

    /**
     * Handles the deletion of a library after user confirmation
     * @param uuid: string UUID of the library to delete
     * @param name: string name of the library to delete, for confirmation message
     */
    async function handleDeleteLibrary(uuid: string, name: string) {
        if (!confirm(`Are you sure you want to delete the library "${name}"? WARNING: All games in this library will be removed!`)) {
            return;
        }

        const res = await lm.deleteLibrary(uuid);
        if (res.success) {
            if (isManageModalOpen) closeManageModal();
        } else if (res.error) {
            alert(res.error);
        }
    }

    /**
     * Handles the removal of a scanned folder from the library after user confirmation
     * @param folderName: string name of the folder to remove
     * @param gameUUID: string UUID of the game associated with the folder
     */
    async function handleRemoveScannedFolder(folderName: string, gameUUID: string) {
        if (!confirm(`Are you sure you want to remove the folder "${folderName}" from the scanned list? It will be re-scanned next time.`)) {
            return;
        }

        const res = await lm.removeScannedFolder(selectedLibUUID, folderName, gameUUID);
        if (!res.success && res.error) {
            alert(res.error);
        }
    }

    /**
     * Handles the scanning of a specific library
     * @param uuid: string UUID of the library to scan
     */
    async function handleScanLibrary(uuid: string) {
        const res = await lm.scanLibrary(uuid);
        if (!res.success && res.error) {
            alert(res.error);
        }
    }

    /**
     * Handles the scanning of all libraries
     */
    async function handleScanAll() {
        const res = await lm.scanAll();
        if (!res.success && res.error) {
            alert(res.error);
        }
    }
</script>

<div class="space-y-6 relative">
    <div class="flex justify-between items-center">
        <div>
            <h1 class="text-3xl font-bold text-white tracking-tight">Libraries</h1>
            <p class="text-gray-400 mt-1">Manage local and mounted game directory paths.</p>
        </div>
        <div class="space-x-2">
            <button onclick={handleScanAll} class="bg-indigo-600 hover:bg-indigo-500 disabled:opacity-50 text-white px-4 py-2 rounded-lg font-medium transition-colors shadow-lg shadow-indigo-500/20">
                Scan All
            </button>
            <button onclick={() => isAddModalOpen = true} class="bg-emerald-600 hover:bg-emerald-500 text-white px-4 py-2 rounded-lg font-medium transition-colors shadow-lg shadow-emerald-500/20">
                + New Library
            </button>
        </div>
    </div>

    <div class="overflow-x-auto bg-[#131f2d] rounded-lg border border-white/10 shadow-sm">
        <table class="w-full text-left border-collapse">
            <thead class="bg-[#1c2a38] text-gray-300 uppercase text-xs font-semibold">
            <tr>
                <th class="px-6 py-4">Name</th>
                <th class="px-6 py-4">Path</th>
                <th class="px-6 py-4">Default platform</th>
                <th class="px-6 py-4 text-right">Actions</th>
            </tr>
            </thead>
            <tbody class="divide-y divide-white/10 text-white">
            {#if lm.isLoading}
                <tr><td colspan="4" class="px-6 py-8 text-center text-gray-400">Loading Libraries...</td></tr>
            {:else if lm.libraries.length === 0}
                <tr><td colspan="4" class="px-6 py-8 text-center text-gray-400">No libraries found. Add one to get started!</td></tr>
            {:else}
                {#each lm.libraries as lib}
                    <tr class="hover:bg-white/5 transition-colors">
                        <td class="px-6 py-4 font-medium">{lib.name}</td>
                        <td class="px-6 py-4 text-gray-400 font-mono text-sm">{lib.folderPath}</td>
                        <td class="px-6 py-4 text-gray-400 text-sm">{platformName(lib.defaultPlatformId) || 'None'}</td>
                        <td class="px-6 py-4 text-right space-x-4">
                            <button onclick={() => openManageModal(lib)} class="text-emerald-400 hover:text-emerald-300 transition-colors text-sm font-medium">Manage</button>
                            <button onclick={() => handleScanLibrary(lib.uuid)} class="text-indigo-400 hover:text-indigo-300 transition-colors text-sm font-medium">Scan</button>
                        </td>
                    </tr>
                {/each}
            {/if}
            </tbody>
        </table>
    </div>

    <!-- Add New Library Modal -->
    {#if isAddModalOpen}
        <div class="fixed inset-0 z-50 flex items-center justify-center p-4">
            <button
                    class="absolute inset-0 w-full h-full bg-black/60 backdrop-blur-sm border-none cursor-default"
                    onclick={closeAddModal}
                    onkeydown={(e) => { if (e.key === 'Escape') closeAddModal(); }}
                    aria-label="Close Modal"
            ></button>

            <div class="bg-[#131f2d] relative z-10 rounded-2xl w-full max-w-md border border-white/10 shadow-2xl overflow-hidden animate-in fade-in zoom-in-95 duration-200" role="dialog" aria-modal="true" tabindex="-1">
                <form onsubmit={handleAddLibrary} class="p-6 space-y-4 bg-[#0f1924]">
                    <div>
                        <!-- svelte-ignore a11y_label_has_associated_control -->
                        <label class="block text-sm font-medium text-gray-300 mb-1.5">Library Name</label>
                        <input bind:value={newName} required placeholder="e.g. GOG Games" class="w-full p-3 bg-[#131f2d] border border-white/10 rounded-lg text-white outline-none focus:border-indigo-500 text-sm" />
                    </div>
                    <div>
                        <!-- svelte-ignore a11y_label_has_associated_control -->
                        <label class="block text-sm font-medium text-gray-300 mb-1.5">Folder Path</label>
                        <input bind:value={newPath} required placeholder="e.g. /mnt/games" class="w-full p-3 bg-[#131f2d] border border-white/10 rounded-lg text-white font-mono outline-none focus:border-indigo-500 text-sm" />
                    </div>
                    <div>
                        <label class="block text-sm font-medium text-gray-300 mb-1.5" for="newPlatform">Default platform</label>
                        <select id="newPlatform" bind:value={newPlatform} class="w-full p-3 bg-[#131f2d] border border-white/10 rounded-lg text-white outline-none focus:border-indigo-500 text-sm">
                            <option value="">None</option>
                            {#each platforms.list as p (p.id)}<option value={p.id}>{p.name}</option>{/each}
                        </select>
                        <p class="text-xs text-gray-500 mt-1">The scan gives it to the new games of this library.</p>
                    </div>

                    <div class="flex justify-end gap-3 pt-4 border-t border-white/10 -mx-6 -mb-6 p-4 bg-[#1c2a38]">
                        <button type="button" onclick={closeAddModal} class="text-gray-400 hover:text-white px-4 py-2 text-sm transition-colors">Cancel</button>
                        <button type="submit" disabled={isAdding} class="bg-indigo-600 text-white px-6 py-2 rounded-lg hover:bg-indigo-500 disabled:opacity-50 text-sm font-medium transition-colors">
                            {isAdding ? 'Saving...' : 'Save'}
                        </button>
                    </div>
                </form>
            </div>
        </div>
    {/if}

    <!-- Manage Library Modal -->
    {#if isManageModalOpen}
        <div class="fixed inset-0 z-50 flex items-center justify-center p-4">
            <button
                    class="absolute inset-0 w-full h-full bg-black/60 backdrop-blur-sm border-none cursor-default"
                    onclick={closeManageModal}
                    onkeydown={(e) => { if (e.key === 'Escape') closeManageModal(); }}
                    aria-label="Close Modal"
            ></button>

            <div class="bg-[#131f2d] relative z-10 w-full max-w-3xl rounded-xl shadow-2xl border border-white/10 flex flex-col max-h-[90vh] overflow-hidden" role="dialog" aria-modal="true" tabindex="-1">
                <div class="p-6 border-b border-white/10 flex justify-between items-center bg-[#1c2a38]">
                    <h2 class="text-xl font-bold text-white">Manage Library</h2>
                    <button onclick={closeManageModal} class="text-gray-400 hover:text-white transition-colors">✕</button>
                </div>

                <div class="overflow-y-auto p-6 space-y-8 flex-1 bg-[#0f1924]">
                    <section>
                        <h3 class="text-xs uppercase text-gray-500 font-bold mb-4 tracking-wider">Library Configuration</h3>
                        <div class="grid grid-cols-1 md:grid-cols-2 gap-4">
                            <div>
                                <label class="block text-xs font-medium text-gray-400 mb-1" for="editName">Library Name</label>
                                <input id="editName" bind:value={editName} class="w-full p-3 bg-[#131f2d] border border-white/10 rounded-lg text-white outline-none focus:border-indigo-500 text-sm" />
                            </div>
                            <div>
                                <label class="block text-xs font-medium text-gray-400 mb-1" for="editPath">Folder Path</label>
                                <input id="editPath" bind:value={editPath} class="w-full p-3 bg-[#131f2d] border border-white/10 rounded-lg text-white font-mono outline-none focus:border-indigo-500 text-sm" />
                            </div>
                            <div>
                                <label class="block text-xs font-medium text-gray-400 mb-1" for="editPlatform">Default platform</label>
                                <select id="editPlatform" bind:value={editPlatform} class="w-full p-3 bg-[#131f2d] border border-white/10 rounded-lg text-white outline-none focus:border-indigo-500 text-sm">
                                    <option value="">None</option>
                                    {#each platforms.list as p (p.id)}<option value={p.id}>{p.name}</option>{/each}
                                </select>
                                <p class="text-xs text-gray-500 mt-1">For games found by later scans; games already there keep theirs.</p>
                            </div>
                        </div>
                        <div class="mt-4 flex justify-end gap-3">
                            <button onclick={() => handleDeleteLibrary(selectedLibUUID, editName)} class="bg-red-500/10 hover:bg-red-500/20 text-red-400 border border-red-500/20 px-4 py-2 rounded-lg text-sm font-medium transition-colors">
                                Delete Library
                            </button>
                            <button onclick={handleUpdateLibrary} disabled={isUpdating} class="bg-indigo-600 hover:bg-indigo-500 disabled:opacity-50 text-white px-5 py-2 rounded-lg text-sm font-medium transition-colors">
                                {isUpdating ? 'Saving...' : 'Save Configuration'}
                            </button>
                        </div>
                    </section>

                    <section class="pt-4 border-t border-white/10">
                        <h3 class="text-xs uppercase text-gray-500 font-bold mb-4 tracking-wider">Scanned Folders</h3>
                        {#if lm.isDetailsLoading}
                            <div class="text-center py-8 text-gray-400">Loading folder data...</div>
                        {:else if lm.manageDetails && lm.manageDetails.scannedFolders}
                            {#if Object.keys(lm.manageDetails.scannedFolders).length === 0}
                                <div class="bg-[#131f2d] rounded-lg p-6 text-center border border-white/5 text-gray-500">
                                    No folders scanned yet.
                                </div>
                            {:else}
                                <div class="bg-[#131f2d] rounded-lg border border-white/5 overflow-hidden max-h-80 overflow-y-auto">
                                    <table class="w-full text-left text-sm">
                                        <thead class="bg-black/20 text-gray-400">
                                        <tr>
                                            <th class="px-4 py-3 font-medium">Folder Name</th>
                                            <th class="px-4 py-3 font-medium text-center">Status</th>
                                            <th class="px-4 py-3 text-right font-medium">Action</th>
                                        </tr>
                                        </thead>
                                        <tbody class="divide-y divide-white/5 text-gray-300">
                                        {#each Object.entries(lm.manageDetails.scannedFolders) as [folderName, gameUUID]}
                                            <tr class="hover:bg-white/5 transition-colors">
                                                <td class="px-4 py-3 font-mono text-xs">{folderName}</td>
                                                <td class="px-4 py-3 text-center">
                                                    {#if gameUUID === "Ignored" || !gameUUID}
                                                        <span class="px-2 py-1 bg-red-500/10 text-red-400 border border-red-500/20 rounded text-[10px] uppercase font-bold tracking-wider">Ignored</span>
                                                    {:else}
                                                        <span class="px-2 py-1 bg-emerald-500/10 text-emerald-400 border border-emerald-500/20 rounded text-[10px] uppercase font-bold tracking-wider">Visible</span>
                                                    {/if}
                                                </td>
                                                <td class="px-4 py-3 text-right">
                                                    <button
                                                            onclick={() => handleRemoveScannedFolder(folderName, String(gameUUID))}
                                                            class="text-red-400 hover:text-red-300 text-xs font-medium transition-colors border border-transparent hover:border-red-500/30 bg-white/5 hover:bg-red-500/10 px-3 py-1.5 rounded"
                                                    >
                                                        Remove
                                                    </button>
                                                </td>
                                            </tr>
                                        {/each}
                                        </tbody>
                                    </table>
                                </div>
                            {/if}
                        {/if}
                    </section>
                </div>
            </div>
        </div>
    {/if}
</div>