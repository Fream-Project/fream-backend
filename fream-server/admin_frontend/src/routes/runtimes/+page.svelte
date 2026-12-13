<script lang="ts">
    /**
     * Runtimes page, sources, releases, uploads and installed runtimes
     */
    import {onMount} from 'svelte';
    import {createRuntimeManager, type RuntimeRelease} from '$lib/runtimes.svelte';
    import {connectToTaskStream, onTaskComplete} from '$lib/taskStore';

    const rm = createRuntimeManager();

    let isModalOpen = $state(false);
    let isSubmitting = $state(false);

    let formName = $state('');
    let formProviderName = $state('GITHUB');
    let formRepoIdentifier = $state('GloriousEggroll/proton-ge-custom');
    let formCategory = $state('Proton');

    let expandedSourceId = $state<string | null>(null);

    // Upload from this computer, firmware / emulator builds that are not on GitHub
    let isUploadOpen = $state(false);
    let uploadFile = $state<File | null>(null);
    let uploadName = $state('');
    let uploadVersion = $state('');
    let uploadCategory = $state('Firmware');
    let uploadProgress = $state<number | null>(null);

    /**
     * Closes the upload dialog
     */
    function closeUpload() {
        if (uploadProgress !== null) return;
        isUploadOpen = false;
        uploadFile = null;
        uploadName = '';
        uploadVersion = '';
        uploadCategory = 'Firmware';
    }

    /**
     * Takes the chosen file
     * @param event: Event file input change
     */
    function onUploadFileChosen(event: Event) {
        const input = event.currentTarget as HTMLInputElement;
        uploadFile = input.files?.[0] ?? null;
    }

    /**
     * Uploads a runtime file
     * @param event: Event form submit
     */
    async function handleUpload(event: Event) {
        event.preventDefault();
        if (!uploadFile) return;
        uploadProgress = 0;
        const res = await rm.uploadRuntime(uploadFile, uploadName.trim(), uploadVersion.trim(), uploadCategory.trim(), (share) => {
            uploadProgress = share;
        });
        uploadProgress = null;
        if (res.success) {
            closeUpload();
        } else if (res.error) {
            alert(`Upload error: ${res.error}`);
        }
    }

    onMount(() => {
        rm.fetchSources();
        rm.fetchInstalledRuntimes();

        const unsubscribe = onTaskComplete((taskName) => {
            if (taskName.startsWith('download-runtime')) {
                rm.fetchInstalledRuntimes();
            }
        });

        return () => unsubscribe();
    });

    /**
     * Closes the new source dialog
     */
    function closeModal() {
        isModalOpen = false;
        formName = '';
        formRepoIdentifier = 'GloriousEggroll/proton-ge-custom';
        formCategory = 'Proton';
    }

    /**
     * Adds the source of the form
     * @param event: Event form submit
     */
    async function handleAddSource(event: Event) {
        event.preventDefault();
        isSubmitting = true;

        const res = await rm.addSource(formName, formProviderName, formRepoIdentifier, formCategory);
        if (res.success) {
            closeModal();
        } else if (res.error) {
            alert(res.error);
        }

        isSubmitting = false;
    }

    /**
     * Opens a source and loads its releases
     * @param sourceId: string source id
     */
    async function toggleExpandSource(sourceId: string) {
        if (expandedSourceId === sourceId) {
            expandedSourceId = null;
        } else {
            expandedSourceId = sourceId;
            if (!rm.activeReleases[sourceId]) {
                await rm.fetchReleasesForSource(sourceId);
            }
        }
    }

    /**
     * Downloads a release to the server
     * @param sourceId: string source id
     * @param release: RuntimeRelease release
     */
    async function handleDownloadRelease(sourceId: string, release: RuntimeRelease) {
        const res = await rm.downloadReleaseToServer(sourceId, release);
        if (res.success && res.taskName) {
            await connectToTaskStream(res.taskName);
        } else if (res.error) {
            alert(`Download error: ${res.error}`);
        }
    }

    /**
     * Deletes a source after confirmation
     * @param id: string source id
     * @param name: string name for the question
     */
    async function handleDeleteSource(id: string, name: string) {
        if (!confirm(`Delete runtime source "${name}"?`)) return;
        const res = await rm.deleteSource(id);
        if (!res.success && res.error) alert(res.error);
    }

    /**
     * Deletes a runtime after confirmation
     * @param id: string runtime id
     * @param name: string name for the question
     * @param versionTag: string version for the question
     */
    async function handleDeleteInstalledRuntime(id: string, name: string, versionTag: string) {
        if (!confirm(`Are you sure you want to delete installed runtime "${name} ${versionTag}" from server storage?`)) {
            return;
        }

        const res = await rm.deleteInstalledRuntime(id);
        if (!res.success && res.error) {
            alert(res.error);
        }
    }

    /**
     * Release is installed already
     * @param sourceName: string source name
     * @param sourceCategory: string category
     * @param versionTag: string version
     * @return boolean true if installed
     */
    function isRuntimeInstalled(sourceName: string, sourceCategory: string, versionTag: string): boolean {
        return rm.installedRuntimes.some(
            r => r.name === sourceName && r.category === sourceCategory && r.versionTag === versionTag
        );
    }
</script>

<div class="mb-8 flex flex-col sm:flex-row sm:items-center justify-between gap-4">
    <div>
        <h1 class="text-3xl font-bold text-white tracking-tight">Runtimes, Emulators & Firmware</h1>
        <p class="text-gray-400 mt-1">Manage reusable runtime packages and release sources. Execution plans are configured on Game Executors.</p>
    </div>
    <div class="flex gap-3 self-start sm:self-auto">
        <a
                href="/executors"
                class="bg-white/10 hover:bg-white/20 text-white px-4 py-2 rounded-lg font-medium transition-colors border border-white/10 flex items-center gap-2"
        >
            Manage Executors
        </a>
        <button
                onclick={() => { isUploadOpen = true; }}
                class="bg-white/10 hover:bg-white/20 text-white px-4 py-2 rounded-lg font-medium transition-colors border border-white/10 flex items-center gap-2"
        >
            <svg xmlns="http://www.w3.org/2000/svg" fill="none" viewBox="0 0 24 24" stroke-width="2" stroke="currentColor" class="w-5 h-5">
                <path stroke-linecap="round" stroke-linejoin="round" d="M3 16.5v2.25A2.25 2.25 0 005.25 21h13.5A2.25 2.25 0 0021 18.75V16.5m-13.5-9L12 3m0 0l4.5 4.5M12 3v13.5" />
            </svg>
            Upload Runtime
        </button>
        <button
                onclick={() => { isModalOpen = true; }}
                class="bg-indigo-600 hover:bg-indigo-500 text-white px-4 py-2 rounded-lg font-medium transition-colors shadow-lg shadow-indigo-500/20 flex items-center gap-2"
        >
            <svg xmlns="http://www.w3.org/2000/svg" fill="none" viewBox="0 0 24 24" stroke-width="2" stroke="currentColor" class="w-5 h-5">
                <path stroke-linecap="round" stroke-linejoin="round" d="M12 4.5v15m7.5-7.5h-15" />
            </svg>
            Add Runtime Source
        </button>
    </div>
</div>

<div class="mb-10">
    <h2 class="text-xl font-bold text-white mb-4 flex items-center gap-2">
        <span>Installed Server Runtimes</span>
        <span class="text-xs px-2.5 py-0.5 rounded-full bg-indigo-500/10 text-indigo-400 border border-indigo-500/20">
            {rm.installedRuntimes.length}
        </span>
    </h2>

    {#if rm.installedRuntimes.length === 0}
        <div class="bg-[#0f1924] border border-white/5 rounded-xl p-6 text-center text-gray-400 text-sm">
            No runtimes installed on the server yet. Select a release source below and click "Download to Server", or upload a file with "Upload Runtime".
        </div>
    {:else}
        <div class="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4">
            {#each rm.installedRuntimes as runtime}
                <div class="bg-[#0f1924] border border-emerald-500/20 rounded-xl p-4 flex flex-col justify-between relative group hover:border-emerald-500/40 transition-all">
                    <div>
                        <div class="flex justify-between items-start gap-2 mb-2 pr-10">
                            <h3 class="text-base font-bold text-white truncate" title="{runtime.name} {runtime.versionTag}">
                                {runtime.name} <span class="text-emerald-400">{runtime.versionTag}</span>
                            </h3>
                        </div>

                        <div class="flex items-center gap-2 mb-3">
                            <span class="px-2 py-0.5 text-xs font-mono bg-emerald-500/10 text-emerald-400 border border-emerald-500/20 rounded-md">
                                {runtime.category}
                            </span>
                            {#if runtime.sizeBytes}
                                <span class="text-xs font-mono text-gray-400">
                                    {(runtime.sizeBytes / (1024 * 1024)).toFixed(1)} MB
                                </span>
                            {/if}
                        </div>

                        {#if runtime.archiveFilename}
                            <p class="text-xs text-gray-500 font-mono truncate" title={runtime.archiveFilename}>
                                {runtime.archiveFilename}
                            </p>
                        {/if}
                    </div>

                    <div class="absolute top-3 right-3 flex items-center gap-1">
                        <button
                                onclick={() => handleDeleteInstalledRuntime(runtime.id, runtime.name, runtime.versionTag)}
                                class="p-1.5 text-gray-500 hover:text-red-400 hover:bg-red-400/10 rounded-md transition-all"
                                title="Delete Installed Runtime"
                        >
                            <svg xmlns="http://www.w3.org/2000/svg" fill="none" viewBox="0 0 24 24" stroke-width="2" stroke="currentColor" class="w-4 h-4">
                                <path stroke-linecap="round" stroke-linejoin="round" d="M14.74 9l-.346 9m-4.788 0L9.26 9m9.968-3.21c.342.052.682.107 1.022.166m-1.022-.165L18.16 19.673a2.25 2.25 0 01-2.244 2.077H8.084a2.25 2.25 0 01-2.244-2.077L4.772 5.79m14.456 0a48.108 48.108 0 00-3.478-.397m-12 .562c.34-.059.68-.114 1.022-.165m0 0a48.11 48.11 0 013.478-.397m7.5 0v-.916c0-1.18-.91-2.164-2.09-2.201a51.964 51.964 0 00-3.32 0c-1.18.037-2.09 1.022-2.09 2.201v.916m7.5 0a48.667 48.667 0 00-7.5 0" />
                            </svg>
                        </button>
                    </div>
                </div>
            {/each}
        </div>
    {/if}
</div>

<h2 class="text-xl font-bold text-white mb-4">Runtime Release Sources</h2>

{#if rm.isLoading}
    <div class="flex justify-center py-20">
        <div class="animate-spin rounded-full h-10 w-10 border-t-2 border-b-2 border-indigo-500"></div>
    </div>
{:else if rm.errorMessage}
    <div class="bg-red-500/10 border border-red-500/20 rounded-lg p-4 text-red-400">
        {rm.errorMessage}
    </div>
{:else if rm.sources.length === 0}
    <div class="bg-[#0f1924] border border-white/5 rounded-2xl p-12 text-center">
        <h3 class="text-lg font-medium text-white mb-1">No Runtime Sources Configured</h3>
        <p class="text-gray-400">Add a source (e.g. 'GloriousEggroll/proton-ge-custom') to fetch and download runtimes.</p>
    </div>
{:else}
    <div class="space-y-4">
        {#each rm.sources as source}
            <div class="bg-[#0f1924] border border-white/10 rounded-xl overflow-hidden transition-all">
                <div class="p-5 flex items-center justify-between gap-4 bg-[#131f2d]">
                    <div class="flex items-center gap-3">
                        <!-- svelte-ignore a11y_consider_explicit_label -->
                        <button
                                onclick={() => toggleExpandSource(source.id)}
                                class="p-1 text-gray-400 hover:text-white transition-colors"
                        >
                            <svg xmlns="http://www.w3.org/2000/svg" fill="none" viewBox="0 0 24 24" stroke-width="2" stroke="currentColor" class="w-5 h-5 transition-transform {expandedSourceId === source.id ? 'rotate-90' : ''}">
                                <path stroke-linecap="round" stroke-linejoin="round" d="M8.25 4.5l7.5 7.5-7.5 7.5" />
                            </svg>
                        </button>
                        <div>
                            <h3 class="text-lg font-bold text-white flex items-center gap-2">
                                {source.name}
                                <span class="px-2 py-0.5 text-xs font-mono bg-indigo-500/20 text-indigo-400 border border-indigo-500/30 rounded-md">
                                    {source.category}
                                </span>
                            </h3>
                            <p class="text-xs text-gray-400 font-mono mt-0.5">
                                Provider: {source.providerName} | Repository: <span class="text-gray-200">{source.repoIdentifier}</span>
                            </p>
                        </div>
                    </div>

                    <div class="flex items-center gap-3">
                        <button
                                onclick={() => toggleExpandSource(source.id)}
                                class="text-xs bg-white/5 hover:bg-white/10 text-gray-300 px-3 py-1.5 rounded-md border border-white/10 transition-colors"
                        >
                            {expandedSourceId === source.id ? 'Hide Releases' : 'Fetch Releases'}
                        </button>
                        <button
                                onclick={() => handleDeleteSource(source.id, source.name)}
                                class="text-gray-500 hover:text-red-400 p-1.5 rounded-md hover:bg-red-500/10 transition-colors"
                                title="Delete Source"
                        >
                            <svg xmlns="http://www.w3.org/2000/svg" fill="none" viewBox="0 0 24 24" stroke-width="2" stroke="currentColor" class="w-4 h-4">
                                <path stroke-linecap="round" stroke-linejoin="round" d="M14.74 9l-.346 9m-4.788 0L9.26 9m9.968-3.21c.342.052.682.107 1.022.166m-1.022-.165L18.16 19.673a2.25 2.25 0 01-2.244 2.077H8.084a2.25 2.25 0 01-2.244-2.077L4.772 5.79m14.456 0a48.108 48.108 0 00-3.478-.397m-12 .562c.34-.059.68-.114 1.022-.165m0 0a48.11 48.11 0 013.478-.397m7.5 0v-.916c0-1.18-.91-2.164-2.09-2.201a51.964 51.964 0 00-3.32 0c-1.18.037-2.09 1.022-2.09 2.201v.916m7.5 0a48.667 48.667 0 00-7.5 0" />
                            </svg>
                        </button>
                    </div>
                </div>

                {#if expandedSourceId === source.id}
                    <div class="p-5 border-t border-white/5 bg-[#0a121a] space-y-3 animate-in fade-in duration-150">
                        {#if !rm.activeReleases[source.id]}
                            <div class="flex justify-center py-6">
                                <div class="animate-spin rounded-full h-6 w-6 border-t-2 border-b-2 border-indigo-500"></div>
                            </div>
                        {:else if rm.activeReleases[source.id].length === 0}
                            <p class="text-xs text-gray-500 italic py-2">No suitable archive releases found for this repository.</p>
                        {:else}
                            <div class="grid grid-cols-1 md:grid-cols-2 gap-3">
                                {#each rm.activeReleases[source.id] as release}
                                    <div class="bg-[#131f2d] border border-white/5 rounded-lg p-3.5 flex justify-between items-center gap-3">
                                        <div class="truncate">
                                            <div class="flex items-center gap-2">
                                                <span class="text-sm font-bold text-white truncate">{release.versionTag}</span>
                                                <span class="text-[10px] text-gray-400 font-mono">{(release.sizeBytes / (1024 * 1024)).toFixed(1)} MB</span>
                                            </div>
                                            <p class="text-xs text-gray-400 font-mono truncate">{release.archiveFilename}</p>
                                        </div>

                                        {#if isRuntimeInstalled(source.name, source.category, release.versionTag)}
                                            <span class="bg-emerald-500/10 text-emerald-400 border border-emerald-500/20 px-3 py-1.5 rounded-md text-xs font-semibold flex items-center gap-1.5 shrink-0">
                                                Installed
                                            </span>
                                        {:else}
                                            <button
                                                    onclick={() => handleDownloadRelease(source.id, release)}
                                                    class="bg-indigo-600/20 hover:bg-indigo-600 text-indigo-300 hover:text-white px-3 py-1.5 rounded-md text-xs font-medium border border-indigo-500/30 transition-all flex items-center gap-1.5 shrink-0"
                                            >
                                                Download to Server
                                            </button>
                                        {/if}
                                    </div>
                                {/each}
                            </div>
                        {/if}
                    </div>
                {/if}
            </div>
        {/each}
    </div>
{/if}

{#if isModalOpen}
    <div class="fixed inset-0 z-50 flex items-center justify-center p-4">
        <button
                class="absolute inset-0 w-full h-full bg-black/60 backdrop-blur-sm cursor-default border-none"
                onclick={closeModal}
                aria-label="Close Modal"
        ></button>

        <div class="relative z-10 bg-[#131f2d] border border-white/10 rounded-2xl shadow-2xl w-full max-w-md overflow-hidden animate-in fade-in zoom-in-95 duration-200">
            <div class="px-6 py-4 border-b border-white/10 flex justify-between items-center bg-[#1c2a38]">
                <h2 class="text-xl font-bold text-white">Add Runtime Source</h2>
                <!-- svelte-ignore a11y_consider_explicit_label -->
                <button onclick={closeModal} class="text-gray-400 hover:text-white transition-colors">
                    <svg xmlns="http://www.w3.org/2000/svg" fill="none" viewBox="0 0 24 24" stroke-width="1.5" stroke="currentColor" class="w-6 h-6">
                        <path stroke-linecap="round" stroke-linejoin="round" d="M6 18L18 6M6 6l12 12" />
                    </svg>
                </button>
            </div>

            <form onsubmit={handleAddSource} class="p-6 space-y-4 bg-[#0f1924]">
                <div>
                    <!-- svelte-ignore a11y_label_has_associated_control -->
                    <label class="block text-sm font-medium text-gray-300 mb-1.5">Source Name</label>
                    <input
                            type="text"
                            bind:value={formName}
                            required
                            placeholder="e.g. GE-Proton Releases"
                            class="w-full bg-[#131f2d] border border-white/10 rounded-lg px-4 py-2.5 text-white placeholder-gray-500 focus:outline-none focus:ring-2 focus:ring-indigo-500/50 focus:border-indigo-500 text-sm"
                    />
                </div>

                <div>
                    <!-- svelte-ignore a11y_label_has_associated_control -->
                    <label class="block text-sm font-medium text-gray-300 mb-1.5">API Provider</label>
                    <select
                            bind:value={formProviderName}
                            class="w-full bg-[#131f2d] border border-white/10 rounded-lg px-4 py-2.5 text-white focus:outline-none focus:ring-2 focus:ring-indigo-500/50 focus:border-indigo-500 text-sm appearance-none"
                    >
                        <option value="GITHUB">GitHub Releases</option>
                    </select>
                </div>

                <div>
                    <!-- svelte-ignore a11y_label_has_associated_control -->
                    <label class="block text-sm font-medium text-gray-300 mb-1.5">Repository Identifier (owner/repo)</label>
                    <input
                            type="text"
                            bind:value={formRepoIdentifier}
                            required
                            placeholder="e.g. GloriousEggroll/proton-ge-custom"
                            class="w-full bg-[#131f2d] border border-white/10 rounded-lg px-4 py-2.5 text-white placeholder-gray-500 focus:outline-none focus:ring-2 focus:ring-indigo-500/50 focus:border-indigo-500 text-sm font-mono"
                    />
                </div>

                <div>
                    <!-- svelte-ignore a11y_label_has_associated_control -->
                    <label class="block text-sm font-medium text-gray-300 mb-1.5">Category</label>
                    <input
                            type="text"
                            bind:value={formCategory}
                            required
                            placeholder="e.g. Proton, Firmware"
                            class="w-full bg-[#131f2d] border border-white/10 rounded-lg px-4 py-2.5 text-white placeholder-gray-500 focus:outline-none focus:ring-2 focus:ring-indigo-500/50 focus:border-indigo-500 text-sm"
                    />
                </div>

                <div class="pt-4 mt-6 border-t border-white/10 flex gap-3 justify-end bg-[#1c2a38] -mx-6 -mb-6 p-4">
                    <button type="button" onclick={closeModal} class="px-4 py-2 text-sm text-gray-400 hover:text-white">
                        Cancel
                    </button>
                    <button
                            type="submit"
                            disabled={isSubmitting}
                            class="bg-indigo-600 hover:bg-indigo-500 text-white px-5 py-2 rounded-lg text-sm font-medium transition-colors"
                    >
                        {isSubmitting ? 'Saving...' : 'Save Source'}
                    </button>
                </div>
            </form>
        </div>
    </div>
{/if}

{#if isUploadOpen}
    <div class="fixed inset-0 z-50 flex items-center justify-center p-4">
        <button
                class="absolute inset-0 w-full h-full bg-black/60 backdrop-blur-sm cursor-default border-none"
                onclick={closeUpload}
                aria-label="Close Modal"
        ></button>

        <div class="relative z-10 bg-[#131f2d] border border-white/10 rounded-2xl shadow-2xl w-full max-w-md overflow-hidden animate-in fade-in zoom-in-95 duration-200">
            <div class="px-6 py-4 border-b border-white/10 flex justify-between items-center bg-[#1c2a38]">
                <h2 class="text-xl font-bold text-white">Upload Runtime</h2>
                <!-- svelte-ignore a11y_consider_explicit_label -->
                <button onclick={closeUpload} class="text-gray-400 hover:text-white transition-colors">
                    <svg xmlns="http://www.w3.org/2000/svg" fill="none" viewBox="0 0 24 24" stroke-width="1.5" stroke="currentColor" class="w-6 h-6">
                        <path stroke-linecap="round" stroke-linejoin="round" d="M6 18L18 6M6 6l12 12" />
                    </svg>
                </button>
            </div>

            <form onsubmit={handleUpload} class="p-6 space-y-4 bg-[#0f1924]">
                <p class="text-xs text-gray-400">
                    For files that are not on GitHub, e.g. a console firmware from the manufacturer's site. The file is stored as is:
                    the executor's ON_RUNTIME_INSTALL steps decide what happens with it ({'{DOWNLOADED_ENTITY_n}'} keeps its file extension;
                    archives can be unpacked with UNPACK_ARCHIVE, other files copied with EXECUTE_COMMAND).
                </p>

                <div>
                    <!-- svelte-ignore a11y_label_has_associated_control -->
                    <label class="block text-sm font-medium text-gray-300 mb-1.5">File</label>
                    <input
                            type="file"
                            required
                            onchange={onUploadFileChosen}
                            class="w-full text-sm text-gray-300 file:mr-3 file:px-3 file:py-1.5 file:rounded-md file:border-0 file:bg-white/10 file:text-white hover:file:bg-white/20"
                    />
                    {#if uploadFile}
                        <p class="text-xs text-gray-500 font-mono mt-1">{(uploadFile.size / (1024 * 1024)).toFixed(1)} MB</p>
                    {/if}
                </div>

                <div>
                    <!-- svelte-ignore a11y_label_has_associated_control -->
                    <label class="block text-sm font-medium text-gray-300 mb-1.5">Name</label>
                    <input
                            type="text"
                            bind:value={uploadName}
                            required
                            placeholder="e.g. Console Firmware"
                            class="w-full bg-[#131f2d] border border-white/10 rounded-lg px-4 py-2.5 text-white placeholder-gray-500 focus:outline-none focus:ring-2 focus:ring-indigo-500/50 focus:border-indigo-500 text-sm"
                    />
                </div>

                <div>
                    <!-- svelte-ignore a11y_label_has_associated_control -->
                    <label class="block text-sm font-medium text-gray-300 mb-1.5">Version</label>
                    <input
                            type="text"
                            bind:value={uploadVersion}
                            required
                            placeholder="e.g. 4.92"
                            class="w-full bg-[#131f2d] border border-white/10 rounded-lg px-4 py-2.5 text-white placeholder-gray-500 focus:outline-none focus:ring-2 focus:ring-indigo-500/50 focus:border-indigo-500 text-sm font-mono"
                    />
                </div>

                <div>
                    <!-- svelte-ignore a11y_label_has_associated_control -->
                    <label class="block text-sm font-medium text-gray-300 mb-1.5">Category</label>
                    <input
                            type="text"
                            bind:value={uploadCategory}
                            required
                            placeholder="e.g. Firmware, Emulator"
                            class="w-full bg-[#131f2d] border border-white/10 rounded-lg px-4 py-2.5 text-white placeholder-gray-500 focus:outline-none focus:ring-2 focus:ring-indigo-500/50 focus:border-indigo-500 text-sm"
                    />
                </div>

                {#if uploadProgress !== null}
                    <div>
                        <div class="h-2 bg-white/10 rounded-full overflow-hidden">
                            <div class="h-full bg-indigo-500 transition-all" style="width: {(uploadProgress * 100).toFixed(1)}%"></div>
                        </div>
                        <p class="text-xs text-gray-400 font-mono mt-1">{(uploadProgress * 100).toFixed(0)} %</p>
                    </div>
                {/if}

                <div class="pt-4 mt-6 border-t border-white/10 flex gap-3 justify-end bg-[#1c2a38] -mx-6 -mb-6 p-4">
                    <button type="button" onclick={closeUpload} disabled={uploadProgress !== null} class="px-4 py-2 text-sm text-gray-400 hover:text-white disabled:opacity-40">
                        Cancel
                    </button>
                    <button
                            type="submit"
                            disabled={uploadProgress !== null || !uploadFile}
                            class="bg-indigo-600 hover:bg-indigo-500 disabled:opacity-50 text-white px-5 py-2 rounded-lg text-sm font-medium transition-colors"
                    >
                        {uploadProgress !== null ? 'Uploading...' : 'Upload'}
                    </button>
                </div>
            </form>
        </div>
    </div>
{/if}
