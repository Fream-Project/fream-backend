<script lang="ts">
    /**
     * Executors page, view, add and delete executors
     */
    import PlatformChooser from '$lib/PlatformChooser.svelte';
    import { ensurePlatforms, platformName } from '$lib/platforms.svelte';
    import {onMount} from 'svelte';
    import {createExecutorManager, type ExecutorPayload} from '$lib/executors.svelte';

    const em = createExecutorManager();

    let isModalOpen = $state(false);
    let isSubmitting = $state(false);

    let formName = $state('');
    let formOperatorType = $state<'NativeOperator' | 'CompatibilityRuntimeOperator'>('NativeOperator');
    let formOs = $state('LINUX');
    let formPlatforms = $state<string[]>([]);
    let selectedRuntimeIds = $state<string[]>([]);
    let runtimePickerId = $state('');
    let formTag = $state('');

    onMount(() => {
        ensurePlatforms();
        em.fetchExecutors();
        em.fetchInstalledRuntimes();
    });

    /**
     * Empties the new executor form
     */
    function resetForm() {
        formName = '';
        formOperatorType = 'NativeOperator';
        formOs = 'LINUX';
        formPlatforms = [];
        selectedRuntimeIds = [];
        runtimePickerId = '';
        formTag = '';
    }

    /**
     * Closes the new executor dialog
     */
    function closeModal() {
        isModalOpen = false;
        resetForm();
    }

    /**
     * Adds the chosen runtime to the list
     */
    function addSelectedRuntime() {
        if (!runtimePickerId) return;
        if (!selectedRuntimeIds.includes(runtimePickerId)) {
            selectedRuntimeIds.push(runtimePickerId);
        }
        runtimePickerId = '';
    }

    /**
     * Removes a runtime from the list
     * @param index: number position
     */
    function removeSelectedRuntime(index: number) {
        selectedRuntimeIds.splice(index, 1);
    }

    /**
     * Moves a runtime one step
     * @param index: number position
     * @param direction: -1 | 1 up -1, down 1
     */
    function moveRuntime(index: number, direction: -1 | 1) {
        const target = index + direction;
        if (target < 0 || target >= selectedRuntimeIds.length) return;
        const temp = selectedRuntimeIds[index];
        selectedRuntimeIds[index] = selectedRuntimeIds[target];
        selectedRuntimeIds[target] = temp;
    }

    const OS_NAMES: Record<string, string> = { LINUX: 'Linux', WINDOWS: 'Windows', MAC_OS: 'MacOS', CUSTOM: 'Custom' };

    /**
     * The tag the server gives when the field stays empty, same rule as ExecutorForm.buildOperator
     */
    const defaultTag = $derived.by(() => {
        if (formOperatorType !== 'CompatibilityRuntimeOperator') return `${OS_NAMES[formOs] ?? formOs} Native`;
        const first = em.installedRuntimes.find(r => r.id === selectedRuntimeIds[0]);
        return first?.category?.trim() || 'Compatibility Layer';
    });

    /**
     * Name and version of a runtime
     * @param id: string runtime id
     * @return string label
     */
    function getRuntimeLabel(id: string): string {
        const rt = em.installedRuntimes.find(r => r.id === id);
        return rt ? `[${rt.category}] ${rt.name} ${rt.versionTag}` : id;
    }

    /**
     * Creates the executor of the form
     * @param event: Event form submit
     */
    async function handleAddExecutor(event: Event) {
        event.preventDefault();
        isSubmitting = true;

        const runtimeNames = selectedRuntimeIds.map(id => {
            const rt = em.installedRuntimes.find(r => r.id === id);
            return rt ? `${rt.name} ${rt.versionTag}` : id;
        });

        const payload: ExecutorPayload = {
            name: formName,
            operatorType: formOperatorType,
            hostOs: formOs,
            platformIds: formPlatforms,
            runtimeIds: formOperatorType === 'CompatibilityRuntimeOperator' ? selectedRuntimeIds : [],
            runtimeNames: formOperatorType === 'CompatibilityRuntimeOperator' ? runtimeNames : [],
            tag: formTag
        };

        const res = await em.addExecutor(payload);
        if (res.success) {
            closeModal();
        } else if (res.error) {
            alert(res.error);
        }

        isSubmitting = false;
    }

    /**
     * Deletes an executor after confirmation
     * @param uuid: string executor id
     * @param name: string name for the question
     */
    async function handleDeleteExecutor(uuid: string, name: string) {
        if (!confirm(`Are you sure you want to delete the executor "${name}"? It will be unlinked from all games.`)) {
            return;
        }

        const res = await em.deleteExecutor(uuid);
        if (!res.success && res.error) {
            alert(res.error);
        }
    }
</script>

<div class="mb-8 flex flex-col sm:flex-row sm:items-center justify-between gap-4">
    <div>
        <h1 class="text-3xl font-bold text-white tracking-tight">Game Executors</h1>
        <p class="text-gray-400 mt-1">Manage native and compatibility executors, linked runtime bundles, and execution plans.</p>
    </div>
    <div class="flex gap-3">
        <a
                href="/runtimes"
                class="bg-white/10 hover:bg-white/20 text-white px-4 py-2 rounded-lg font-medium transition-colors border border-white/10 flex items-center gap-2"
        >
            Manage Runtimes
        </a>
        <button
                onclick={() => { resetForm(); isModalOpen = true; }}
                class="bg-indigo-600 hover:bg-indigo-500 text-white px-4 py-2 rounded-lg font-medium transition-colors shadow-lg shadow-indigo-500/20 flex items-center gap-2"
        >
            <svg xmlns="http://www.w3.org/2000/svg" fill="none" viewBox="0 0 24 24" stroke-width="2" stroke="currentColor" class="w-5 h-5">
                <path stroke-linecap="round" stroke-linejoin="round" d="M12 4.5v15m7.5-7.5h-15" />
            </svg>
            Add Executor
        </button>
    </div>
</div>

{#if em.isLoading}
    <div class="flex justify-center py-20">
        <div class="animate-spin rounded-full h-10 w-10 border-t-2 border-b-2 border-indigo-500"></div>
    </div>
{:else if em.errorMessage}
    <div class="bg-red-500/10 border border-red-500/20 rounded-lg p-4 text-red-400">
        {em.errorMessage}
    </div>
{:else if Object.keys(em.executors).length === 0}
    <div class="bg-[#0f1924] border border-white/5 rounded-2xl p-12 text-center">
        <h3 class="text-lg font-medium text-white mb-1">No Executors Found</h3>
        <p class="text-gray-400">Get started by creating your first game executor.</p>
    </div>
{:else}
    <div class="grid grid-cols-1 sm:grid-cols-2 md:grid-cols-3 lg:grid-cols-4 gap-5">
        {#each Object.entries(em.executors) as [uuid, executor]}
            <div class="bg-[#0f1924] border border-indigo-500/10 rounded-xl p-5 hover:border-white/30 transition-all group relative overflow-hidden flex flex-col justify-between">

                <div class="absolute top-3 right-3 flex items-center gap-1 z-20">
                    <a
                            href="/executors/{uuid}"
                            class="p-1.5 text-gray-400 hover:text-white hover:bg-white/10 rounded-md transition-all"
                            title="Edit Executor & Execution Plan"
                    >
                        <svg xmlns="http://www.w3.org/2000/svg" fill="none" viewBox="0 0 24 24" stroke-width="1.8" stroke="currentColor" class="w-4 h-4">
                            <path stroke-linecap="round" stroke-linejoin="round" d="M9.594 3.94c.09-.542.56-.94 1.11-.94h2.593c.55 0 1.02.398 1.11.94l.213 1.281c.063.374.313.686.645.87.074.04.147.083.22.127.325.196.72.257 1.075.124l1.217-.456a1.125 1.125 0 011.37.49l1.296 2.247a1.125 1.125 0 01-.26 1.431l-1.003.827c-.293.241-.438.613-.43.992a7.723 7.723 0 010 .255c-.008.378.137.75.43.991l1.004.827c.424.35.534.955.26 1.43l-1.298 2.247a1.125 1.125 0 01-1.369.491l-1.217-.456c-.355-.133-.75-.072-1.076.124a6.47 6.47 0 01-.22.128c-.331.183-.581.495-.644.869l-.213 1.281c-.09.543-.56.94-1.11.94h-2.594c-.55 0-1.019-.398-1.11-.94l-.213-1.281c-.062-.374-.312-.686-.644-.87a6.52 6.52 0 01-.22-.127c-.325-.196-.72-.257-1.076-.124l-1.217.456a1.125 1.125 0 01-1.369-.49l-1.297-2.247a1.125 1.125 0 01.26-1.431l1.004-.827c.292-.24.437-.613.43-.991a6.932 6.932 0 010-.255c.007-.38-.138-.751-.43-.992l-1.004-.827a1.125 1.125 0 01-.26-1.43l1.297-2.247a1.125 1.125 0 011.37-.491l1.216.456c.356.133.751.072 1.076-.124.072-.044.146-.086.22-.128.332-.183.582-.495.644-.869l.214-1.28Z" />
                            <path stroke-linecap="round" stroke-linejoin="round" d="M15 12a3 3 0 1 1-6 0 3 3 0 0 1 6 0Z" />
                        </svg>
                    </a>

                    <button
                            onclick={() => handleDeleteExecutor(uuid, executor.name || 'Unnamed Executor')}
                            class="p-1.5 text-gray-500 hover:text-red-400 hover:bg-red-400/10 rounded-md transition-all"
                            title="Delete Executor"
                    >
                        <svg xmlns="http://www.w3.org/2000/svg" fill="none" viewBox="0 0 24 24" stroke-width="2" stroke="currentColor" class="w-4 h-4">
                            <path stroke-linecap="round" stroke-linejoin="round" d="M6 18L18 6M6 6l12 12" />
                        </svg>
                    </button>
                </div>

                <div>
                    <h3 class="text-lg font-bold text-white mb-2 pr-14 truncate" title={executor.name}>
                        {executor.name || 'Unnamed Executor'}
                    </h3>

                    <div class="flex flex-wrap gap-1.5 mb-3">
                        <span class="px-2.5 py-1 text-xs font-semibold bg-indigo-500/10 text-indigo-400 border border-indigo-500/20 rounded-md">
                            {executor.operatorType === 'CompatibilityRuntimeOperator' ? 'Compatibility' : 'Native'}
                        </span>

                        {#if executor.hostOs}
                            <span class="px-2 py-1 text-xs font-mono bg-white/5 text-gray-300 border border-white/10 rounded-md">
                                {executor.hostOs}
                            </span>
                        {/if}
                        {#each executor.platformIds ?? [] as pid}
                            {#if platformName(pid)}
                                <span class="px-2 py-1 text-xs bg-emerald-500/10 text-emerald-300 border border-emerald-500/20 rounded-md" title="Suited for this game platform">
                                    {platformName(pid)}
                                </span>
                            {/if}
                        {/each}

                        {#if executor.tag}
                            <span class="px-2 py-1 text-xs font-mono bg-amber-500/10 text-amber-400 border border-amber-500/20 rounded-md">
                                {executor.tag}
                            </span>
                        {/if}
                    </div>

                    {#if executor.runtimeNames && executor.runtimeNames.length > 0}
                        <div class="space-y-1 mt-2">
                            {#each executor.runtimeNames as rtName, idx}
                                <div class="flex items-center gap-1.5 text-xs font-mono bg-emerald-500/10 text-emerald-400 border border-emerald-500/20 rounded-md px-2 py-1 truncate">
                                    <span class="text-[10px] text-emerald-300/70">#{idx}</span>
                                    <span class="truncate">{rtName}</span>
                                </div>
                            {/each}
                        </div>
                    {/if}
                </div>

                <div class="mt-5 pt-3 border-t border-white/5 flex justify-between items-center text-xs text-gray-400 font-mono">
                    <span>{executor.gameUUIDs?.length || 0} Linked Games</span>
                </div>
            </div>
        {/each}
    </div>
{/if}

<!-- Add executor modal -->
{#if isModalOpen}
    <div class="fixed inset-0 z-50 flex items-center justify-center p-4">
        <button
                class="absolute inset-0 w-full h-full bg-black/60 backdrop-blur-sm cursor-default border-none"
                onclick={closeModal}
                aria-label="Close Modal"
        ></button>

        <div class="relative z-10 bg-[#131f2d] border border-white/10 rounded-2xl shadow-2xl w-full max-w-lg overflow-hidden animate-in fade-in zoom-in-95 duration-200">
            <div class="px-6 py-4 border-b border-white/10 flex justify-between items-center bg-[#1c2a38]">
                <h2 class="text-xl font-bold text-white">Add New Executor</h2>
                <!-- svelte-ignore a11y_consider_explicit_label -->
                <button onclick={closeModal} class="text-gray-400 hover:text-white transition-colors">
                    <svg xmlns="http://www.w3.org/2000/svg" fill="none" viewBox="0 0 24 24" stroke-width="1.5" stroke="currentColor" class="w-6 h-6">
                        <path stroke-linecap="round" stroke-linejoin="round" d="M6 18L18 6M6 6l12 12" />
                    </svg>
                </button>
            </div>

            <form onsubmit={handleAddExecutor} class="p-6 space-y-5 bg-[#0f1924]">
                <div>
                    <!-- svelte-ignore a11y_label_has_associated_control -->
                    <label class="block text-sm font-medium text-gray-300 mb-1.5">Executor Name</label>
                    <input
                            type="text"
                            bind:value={formName}
                            required
                            placeholder="e.g. GE-Proton 10 (with VC++ Redist)"
                            class="w-full bg-[#131f2d] border border-white/10 rounded-lg px-4 py-2.5 text-white placeholder-gray-500 focus:outline-none focus:ring-2 focus:ring-indigo-500/50 text-sm"
                    />
                </div>

                <div class="grid grid-cols-1 sm:grid-cols-2 gap-4">
                    <div>
                        <!-- svelte-ignore a11y_label_has_associated_control -->
                        <label class="block text-sm font-medium text-gray-300 mb-1.5">Execution Type</label>
                        <select
                                bind:value={formOperatorType}
                                class="w-full bg-[#131f2d] border border-white/10 rounded-lg px-4 py-2.5 text-white focus:outline-none focus:ring-2 focus:ring-indigo-500/50 text-sm"
                        >
                            <option value="NativeOperator">Native Execution</option>
                            <option value="CompatibilityRuntimeOperator">Compatibility Layer / Emulator</option>
                        </select>
                    </div>

                    <div>
                        <!-- svelte-ignore a11y_label_has_associated_control -->
                        <label class="block text-sm font-medium text-gray-300 mb-1.5">Runs on (client system)</label>
                        <select
                                bind:value={formOs}
                                class="w-full bg-[#131f2d] border border-white/10 rounded-lg px-4 py-2.5 text-white focus:outline-none focus:ring-2 focus:ring-indigo-500/50 text-sm"
                        >
                            <option value="LINUX">Linux</option>
                            <option value="WINDOWS">Windows</option>
                            <option value="MAC_OS">MacOS</option>
                            <option value="CUSTOM">Custom</option>
                        </select>
                    </div>
                </div>

                <div>
                    <!-- svelte-ignore a11y_label_has_associated_control -->
                    <label class="block text-sm font-medium text-gray-300 mb-1.5">Suited for game platforms (optional)</label>
                    <PlatformChooser bind:selected={formPlatforms} hint="Only a hint when choosing executors for a game." />
                </div>

                <div>
                    <!-- svelte-ignore a11y_label_has_associated_control -->
                    <label class="block text-sm font-medium text-gray-300 mb-1.5">Tag Override (Optional)</label>
                    <p class="text-xs text-gray-500 mb-1.5">Without an override the tag is the category of the first linked runtime, for native execution the system plus Native.</p>
                    <input
                            type="text"
                            bind:value={formTag}
                            placeholder={`Empty: ${defaultTag}`}
                            class="w-full bg-[#131f2d] border border-white/10 rounded-lg px-4 py-2.5 text-white placeholder-gray-500 focus:outline-none focus:ring-2 focus:ring-indigo-500/50 text-sm"
                    />
                </div>

                {#if formOperatorType === 'CompatibilityRuntimeOperator'}
                    <div class="animate-in fade-in slide-in-from-top-2 space-y-3 border-t border-white/10 pt-4">
                        <!-- svelte-ignore a11y_label_has_associated_control -->
                        <label class="block text-sm font-medium text-gray-300">Linked Runtimes</label>

                        {#if em.installedRuntimes.length === 0}
                            <div class="text-xs text-amber-400 bg-amber-500/10 border border-amber-500/20 rounded-lg p-3">
                                No installed runtimes found on server. Please download one in the <a href="/runtimes" class="underline font-bold">Runtimes Manager</a> first.
                            </div>
                        {:else}
                            <div class="flex gap-2">
                                <select
                                        bind:value={runtimePickerId}
                                        class="flex-1 bg-[#131f2d] border border-white/10 rounded-lg px-3 py-2 text-white text-sm focus:outline-none focus:ring-2 focus:ring-indigo-500/50"
                                >
                                    <option value="">-- Select Runtime to Add --</option>
                                    {#each em.installedRuntimes as runtime}
                                        <option value={runtime.id}>
                                            [{runtime.category}] {runtime.name} {runtime.versionTag}
                                        </option>
                                    {/each}
                                </select>
                                <button
                                        type="button"
                                        onclick={addSelectedRuntime}
                                        disabled={!runtimePickerId}
                                        class="bg-indigo-600/20 hover:bg-indigo-600 text-indigo-300 hover:text-white px-3 py-2 rounded-lg text-xs font-medium border border-indigo-500/30 transition-all disabled:opacity-40"
                                >
                                    + Add
                                </button>
                            </div>

                            {#if selectedRuntimeIds.length === 0}
                                <p class="text-xs text-gray-500 italic">No runtimes added yet. Add at least one runtime.</p>
                            {:else}
                                <div class="space-y-2 max-h-44 overflow-y-auto pr-1">
                                    {#each selectedRuntimeIds as rId, idx}
                                        <div class="flex items-center justify-between gap-2 bg-[#131f2d] border border-white/10 rounded-lg px-3 py-2 text-xs">
                                            <div class="flex items-center gap-2 truncate">
                                                <span class="px-1.5 py-0.5 rounded bg-emerald-500/10 text-emerald-400 border border-emerald-500/20 font-mono">
                                                    &#123;RUNTIME_PATH_{idx}&#125;
                                                </span>
                                                <span class="text-white truncate">{getRuntimeLabel(rId)}</span>
                                            </div>
                                            <div class="flex items-center gap-1 shrink-0">
                                                <button type="button" onclick={() => moveRuntime(idx, -1)} disabled={idx === 0} class="p-1 text-gray-400 hover:text-white disabled:opacity-30">&uarr;</button>
                                                <button type="button" onclick={() => moveRuntime(idx, 1)} disabled={idx === selectedRuntimeIds.length - 1} class="p-1 text-gray-400 hover:text-white disabled:opacity-30">&darr;</button>
                                                <button type="button" onclick={() => removeSelectedRuntime(idx)} class="p-1 text-gray-400 hover:text-red-400">&times;</button>
                                            </div>
                                        </div>
                                    {/each}
                                </div>
                            {/if}
                        {/if}
                    </div>
                {/if}

                <div class="pt-4 mt-6 border-t border-white/10 flex gap-3 justify-end bg-[#1c2a38] -mx-6 -mb-6 p-4">
                    <button
                            type="button"
                            onclick={closeModal}
                            class="px-4 py-2 text-sm font-medium text-gray-400 hover:text-white transition-colors"
                    >
                        Cancel
                    </button>
                    <button
                            type="submit"
                            disabled={isSubmitting || (formOperatorType === 'CompatibilityRuntimeOperator' && selectedRuntimeIds.length === 0)}
                            class="bg-indigo-600 hover:bg-indigo-500 disabled:opacity-50 disabled:cursor-not-allowed text-white px-5 py-2 rounded-lg text-sm font-medium transition-colors shadow-lg shadow-indigo-500/20"
                    >
                        {isSubmitting ? 'Saving...' : 'Create Executor'}
                    </button>
                </div>
            </form>
        </div>
    </div>
{/if}