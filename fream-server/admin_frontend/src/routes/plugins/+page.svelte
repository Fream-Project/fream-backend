<script lang="ts">
    /**
     * Plugins page, installed plugins, uploads, repositories, check before restart, plugin config
     */
    import {onMount} from 'svelte';
    import {
        createPluginManager,
        groupedFingerprint,
        kindLabel,
        type LaunchRecord,
        type LaunchState,
        needsConfirmation,
        type PluginItem,
        type RepositoryPreview,
        type RepositoryView
    } from '$lib/plugins.svelte';
    import {restartServer, serverRestart} from '$lib/serverRestart.svelte';

    const pm = createPluginManager();

    let busy = $state<string | null>(null);
    let error = $state<string | null>(null);

    // Upload
    let isUploadOpen = $state(false);
    let uploadJar = $state<File | null>(null);
    let uploadSig = $state<File | null>(null);
    let uploadProgress = $state<number | null>(null);

    // Check before restart: the warnings are only shown when there are some
    let checkState = $state<LaunchState | null>(null);
    const restarting = $derived(serverRestart.active);

    // Configuration, own page or generic form
    let configPlugin = $state<PluginItem | null>(null);
    let configValues = $state<Record<string, string>>({});
    let configFrame = $state<HTMLIFrameElement | null>(null);

    // Repositories
    let isRepoModalOpen = $state(false);
    let newRepoUrl = $state('');
    let repoError = $state<string | null>(null);
    let openRepos = $state<Record<string, boolean>>({});

    /**
     * Installed plugins from this repository that still update automatically, block removing it
     * @param url: string
     * @return string[]
     */
    function blockingPlugins(url: string): string[] {
        return pm.plugins.filter((p) => p.origin?.repository === url && p.origin.autoUpdate).map((p) => p.name || p.id);
    }

    /**
     * The catalog read before adding it: the admin confirms its key first
     */
    let repoPreview = $state<RepositoryPreview | null>(null);

    /**
     * Asks for the key of a new repository
     * @param event: Event form submit
     */
    async function addRepository(event: Event) {
        event.preventDefault();
        repoError = null;
        repoPreview = null;
        busy = 'repo-add';
        const res = await pm.previewRepository(newRepoUrl.trim());
        busy = null;
        if (res.preview) repoPreview = res.preview;
        else repoError = res.error ?? 'Could not read the repository';
    }

    /**
     * Adds the repository after the key was confirmed
     */
    async function confirmAddRepository() {
        if (!repoPreview) return;
        repoError = null;
        busy = 'repo-add';
        const res = await pm.addRepository(repoPreview.url, repoPreview.fingerprint);
        busy = null;
        if (res.success) {
            newRepoUrl = '';
            repoPreview = null;
        } else repoError = res.error ?? 'Could not add the repository';
    }

    /**
     * Trusts the changed key of a repository
     * @param repo: RepositoryView repository
     */
    async function confirmKey(repo: RepositoryView) {
        repoError = null;
        busy = `key-${repo.url}`;
        const res = await pm.confirmRepositoryKey(repo.url, repo.keyChange?.fingerprint ?? null);
        busy = null;
        if (!res.success) repoError = res.error ?? 'Could not confirm the key';
    }

    /**
     * Removes a repository after confirmation
     * @param url: string catalog URL
     */
    async function removeRepository(url: string) {
        repoError = null;
        const res = await pm.removeRepository(url);
        if (!res.success) repoError = res.error ?? 'Could not remove the repository';
    }

    const kindStyle: Record<string, string> = {
        server: 'bg-sky-500/15 text-sky-300 border-sky-500/30',
        client: 'bg-fuchsia-500/15 text-fuchsia-300 border-fuchsia-500/30',
        'client-server': 'bg-violet-500/15 text-violet-300 border-violet-500/30'
    };

    const stateStyle: Record<string, string> = {
        ENABLED: 'bg-emerald-500/15 text-emerald-300 border-emerald-500/30',
        DISABLED: 'bg-gray-500/15 text-gray-300 border-gray-500/30',
        WAITING_FOR_DEPENDENCY: 'bg-amber-500/15 text-amber-300 border-amber-500/30',
        REJECTED: 'bg-red-500/15 text-red-300 border-red-500/30'
    };
    const stateLabel: Record<string, string> = {
        ENABLED: 'Enabled',
        DISABLED: 'Disabled',
        WAITING_FOR_DEPENDENCY: 'Waiting for dependency',
        REJECTED: 'Rejected'
    };
    const signatureLabel: Record<string, string> = {
        SIGNED_TRUSTED: 'Signed (trusted key)',
        SIGNED_UNKNOWN_KEY: 'Signed with an unknown key',
        UNSIGNED: 'Not signed',
        SIGNATURE_INVALID: 'Signature invalid (jar changed after signing)',
        SIGNATURE_LOST: 'Signature lost (was trusted before)'
    };

    /**
     * Launcher record of a plugin
     * @param id: string plugin id
     * @return LaunchRecord | undefined record, undefined if none
     */
    function record(id: string): LaunchRecord | undefined {
        return pm.launch?.state.plugins[id];
    }

    /**
     * Plugin is removed at the next restart
     * @param id: string plugin id
     * @return boolean true if pending
     */
    function pendingRemoval(id: string): boolean {
        return pm.launch?.state.pendingRemoval.includes(id) ?? false;
    }

    /**
     * Runs an action with busy state and error
     * @param key: string busy key
     * @param action: () => Promise API call
     */
    async function act(key: string, action: () => Promise<{ success: boolean; error?: string }>) {
        busy = key;
        error = null;
        const res = await action();
        if (!res.success) error = res.error ?? 'Unknown error';
        busy = null;
    }

    /**
     * Deletes all data of a plugin after confirmation
     * @param p: PluginItem plugin
     */
    async function deleteData(p: PluginItem) {
        if (!confirm(`Delete ALL data of "${p.name || p.id}" (its tables, stored values and settings)? A backup is made first.`)) return;
        await act(`data-${p.id}`, () => pm.deleteData(p.id));
    }

    /**
     * Marks a plugin for removal or takes it back
     * @param p: PluginItem plugin
     * @param value: boolean remove
     */
    async function uninstall(p: PluginItem, value: boolean) {
        if (value && !confirm(`Uninstall "${p.name || p.id}" at the next restart? Its data stays until you delete it.`)) return;
        await act(`uninstall-${p.id}`, () => pm.uninstall(p.id, value));
    }

    /**
     * Closes the upload dialog
     */
    function closeUpload() {
        if (uploadProgress !== null) return;
        isUploadOpen = false;
        uploadJar = null;
        uploadSig = null;
    }

    /**
     * Uploads jar and signature
     * @param event: Event form submit
     */
    async function handleUpload(event: Event) {
        event.preventDefault();
        if (!uploadJar) return;
        uploadProgress = 0;
        const res = await pm.upload(uploadJar, uploadSig, (share) => (uploadProgress = share));
        uploadProgress = null;
        if (res.success) closeUpload();
        else error = res.error ?? 'Upload failed';
    }

    /**
     * Checks the launch, shows warnings or restarts at once
     */
    async function openCheck() {
        busy = 'check';
        error = null;
        const res = await pm.check();
        busy = null;
        if (res.error) error = res.error;
        else if (res.state && hasWarnings(res.state)) checkState = res.state;
        else await restart();
    }

    /**
     * Something the admin has to decide or see before the restart: a plugin without trusted signature that is not
     * confirmed, also one that lost its signature, problems of plugins or staged jars, warnings of the server, plugins
     * the admin confirmed for exactly this jar count as fine
     * @param state: LaunchState
     * @return boolean
     */
    function hasWarnings(state: LaunchState): boolean {
        return state.warnings.length > 0 || Object.keys(state.stagingProblems).length > 0
            || Object.values(state.plugins).some((r) => needsConfirmation(r) || r.problems.length > 0);
    }

    /**
     * Confirms or revokes a jar and checks again
     * @param id: string plugin id
     * @param value: boolean confirmed
     */
    async function confirmRecord(id: string, value: boolean) {
        await act(`accept-${id}`, () => pm.accept(id, value));
        const res = await pm.check();
        if (res.state) checkState = res.state;
    }

    /**
     * Restarts the server
     */
    async function restart() {
        error = null;
        checkState = null;
        const refused = await restartServer();
        if (refused) error = refused;
    }

    /**
     * Opens the settings of a plugin
     * @param p: PluginItem plugin
     */
    function openConfig(p: PluginItem) {
        configPlugin = p;
        configValues = Object.fromEntries(p.settings.map((s) => [s.key, s.value]));
    }

    /**
     * The plugin's own page gets the login and the look of the admin UI
     */
    function initFrame() {
        if (!configFrame?.contentWindow || !configPlugin) return;
        configFrame.contentWindow.postMessage({
            type: 'fream:init',
            pluginId: configPlugin.id,
            token: localStorage.getItem('token'),
            theme: 'dark'
        }, window.location.origin);
    }

    /**
     * Saves the plugin settings
     * @param event: Event form submit
     */
    async function saveConfig(event: Event) {
        event.preventDefault();
        if (!configPlugin) return;
        for (const s of configPlugin.settings) {
            // A secret field left empty keeps the saved value
            if (s.secret && !configValues[s.key]) continue;
            if (configValues[s.key] !== s.value) {
                const res = await pm.saveSetting(s.key, configValues[s.key]);
                if (!res.success) {
                    error = res.error ?? 'Saving failed';
                    return;
                }
            }
        }
        configPlugin = null;
    }

    /**
     * Installs a plugin from a repository
     * @param repository: string catalog URL
     * @param id: string plugin id
     * @param version: string | null version, null for latest
     */
    async function install(repository: string, id: string, version: string | null = null) {
        await act(`install-${id}`, () => pm.installFromRepository(repository, id, version));
    }

    const pendingChanges = $derived(pm.staged.length + (pm.launch?.state.pendingRemoval.length ?? 0));
    const checkRecords = $derived(checkState ? Object.values(checkState.plugins) : []);
    const unconfirmed = $derived(checkRecords.filter(needsConfirmation));

    onMount(() => {
        pm.refresh().catch((e) => (error = e.message));
        pm.fetchRepositories();
    });
</script>

<div class="mb-8 flex flex-col sm:flex-row sm:items-center justify-between gap-4">
    <div>
        <h1 class="text-2xl font-bold text-white">Plugins</h1>
        {#if pm.launch}
            <p class="text-sm text-gray-400 mt-1">Plugin folder: <span class="font-mono text-gray-300">{pm.launch.directory}</span></p>
        {/if}
    </div>
    <div class="flex flex-wrap gap-3">
        <button onclick={() => { repoError = null; isRepoModalOpen = true; }}
                class="px-4 py-2 rounded-lg text-sm font-medium bg-white/10 text-white hover:bg-white/20 transition-colors">
            Manage plugin repositories
        </button>
        <button onclick={() => (isUploadOpen = true)}
                class="px-4 py-2 rounded-lg text-sm font-medium bg-white/10 text-white hover:bg-white/20 transition-colors">
            Upload plugin
        </button>
        <button onclick={openCheck} disabled={busy === 'check' || restarting}
                class="px-4 py-2 rounded-lg text-sm font-medium bg-indigo-600 text-white hover:bg-indigo-500 transition-colors disabled:opacity-50">
            {busy === 'check' ? 'Checking...' : 'Check and restart'}
        </button>
    </div>
</div>

{#if error}
    <div class="mb-6 rounded-lg border border-red-500/30 bg-red-500/10 px-4 py-3 text-sm text-red-200 flex justify-between gap-4">
        <span>{error}</span>
        <button class="text-red-300 hover:text-white" onclick={() => (error = null)}>Dismiss</button>
    </div>
{/if}

{#if pm.launch?.startError}
    <div class="mb-6 rounded-lg border border-red-500/30 bg-red-500/10 px-4 py-3 text-sm text-red-200">
        <p class="font-semibold">Plugin start problem</p>
        <p>{pm.launch.startError}</p>
    </div>
{/if}

{#if pm.launch && pm.launch.state.warnings.length > 0}
    <div class="mb-6 rounded-lg border border-amber-500/30 bg-amber-500/10 px-4 py-3 text-sm text-amber-200 space-y-1">
        {#each pm.launch.state.warnings as w (w)}<p>{w}</p>{/each}
    </div>
{/if}

{#if pendingChanges > 0}
    <div class="mb-6 rounded-lg border border-indigo-500/30 bg-indigo-500/10 px-4 py-3 text-sm text-indigo-200">
        {pendingChanges} change(s) wait for a restart.
    </div>
{/if}

<!-- Installed plugins -->
<section class="mb-10">
    <h2 class="text-lg font-semibold text-white mb-3">Installed</h2>
    {#if pm.plugins.length === 0 && !pm.loading}
        <p class="text-sm text-gray-400">No plugin is installed.</p>
    {/if}
    <div class="space-y-3">
        {#each pm.plugins as p (p.id)}
            {@const r = record(p.id)}
            <div class="rounded-xl border border-white/10 bg-[#131f2d] p-4">
                <div class="flex flex-col md:flex-row md:items-start justify-between gap-4">
                    <div class="min-w-0">
                        <div class="flex flex-wrap items-center gap-2">
                            <span class="text-white font-semibold">{p.name || p.id}</span>
                            <span class="text-xs text-gray-400 font-mono">{p.id} {p.version}</span>
                            <span class="text-xs px-2 py-0.5 rounded-full border {stateStyle[p.state]}">{stateLabel[p.state]}</span>
                            <span class="text-xs px-2 py-0.5 rounded-full border {kindStyle[p.kind]}">{kindLabel[p.kind]}</span>
                            {#if pendingRemoval(p.id)}
                                <span class="text-xs px-2 py-0.5 rounded-full border bg-red-500/15 text-red-300 border-red-500/30">Removed at restart</span>
                            {/if}
                        </div>
                        {#if p.description}<p class="text-sm text-gray-300 mt-1">{p.description}</p>{/if}
                        {#if p.author}<p class="text-xs text-gray-500 mt-1">by {p.author}</p>{/if}
                        {#if p.origin}
                            {@const offer = pm.offerFromOrigin(p)}
                            <div class="flex flex-wrap items-center gap-3 mt-2 text-xs">
                                <span class="text-gray-400">From <span class="font-mono">{p.origin.repository}</span></span>
                                {#if !p.origin.repositoryPresent}
                                    <span class="text-amber-300">Repository removed: no updates</span>
                                {/if}
                                <label class="flex items-center gap-1.5 text-gray-300 {p.origin.repositoryPresent ? 'cursor-pointer' : 'opacity-50'}">
                                    <input type="checkbox" checked={p.origin.autoUpdate}
                                           disabled={busy === `auto-${p.id}` || (!p.origin.repositoryPresent && !p.origin.autoUpdate)}
                                           onchange={(e) => act(`auto-${p.id}`, () => pm.setAutoUpdate(p.id, (e.currentTarget as HTMLInputElement).checked))} />
                                    Auto update
                                </label>
                                {#if offer?.updateAvailable && p.origin.repositoryPresent}
                                    <button onclick={() => install(p.origin!.repository, p.id, offer.latestCompatible)} disabled={busy === `install-${p.id}`}
                                            class="px-2 py-1 rounded bg-indigo-600 text-white hover:bg-indigo-500 disabled:opacity-50">
                                        {busy === `install-${p.id}` ? 'Downloading...' : `Update to ${offer.latestCompatible}`}
                                    </button>
                                {/if}
                            </div>
                        {:else}
                            <p class="text-xs text-gray-500 mt-2">Uploaded by hand (no automatic updates)</p>
                        {/if}
                        {#if r}
                            <p class="text-xs mt-1 {r.signature === 'SIGNED_TRUSTED' ? 'text-gray-400' : 'text-amber-300'}">
                                {signatureLabel[r.signature]}{r.trustedKeyName ? ` (${r.trustedKeyName})` : ''}
                            </p>
                        {/if}
                        {#if p.dependencies.length > 0}
                            <p class="text-xs text-gray-400 mt-1">
                                Needs: {p.dependencies.map((d) => `${d.pluginId} ${d.versions}${d.optional ? ' (optional)' : ''}`).join(', ')}
                            </p>
                        {/if}
                        {#if p.hasClientPart}
                            <p class="text-xs text-gray-400 mt-1">Has a client part{p.clientRequired ? ' (required for every user)' : ''}</p>
                        {/if}
                        {#each p.problems as problem (problem)}
                            <p class="text-xs text-red-300 mt-1">{problem}</p>
                        {/each}
                        {#each r?.warnings ?? [] as w (w)}
                            <p class="text-xs text-amber-300 mt-1">{w}</p>
                        {/each}
                    </div>
                    <div class="flex flex-wrap items-center gap-2 shrink-0">
                        {#if p.hasConfigPage || p.settings.length > 0}
                            <button onclick={() => openConfig(p)} title="Configuration" aria-label="Configuration"
                                    class="p-2 rounded-lg text-gray-300 hover:text-white hover:bg-white/10 transition-colors">
                                <svg xmlns="http://www.w3.org/2000/svg" fill="none" viewBox="0 0 24 24" stroke-width="1.5" stroke="currentColor" class="w-5 h-5">
                                    <path stroke-linecap="round" stroke-linejoin="round" d="M9.594 3.94c.09-.542.56-.94 1.11-.94h2.593c.55 0 1.02.398 1.11.94l.213 1.281c.063.374.313.686.645.87.074.04.147.083.22.127.325.196.72.257 1.075.124l1.217-.456a1.125 1.125 0 0 1 1.37.49l1.296 2.247a1.125 1.125 0 0 1-.26 1.431l-1.003.827c-.293.241-.438.613-.43.992a7.723 7.723 0 0 1 0 .255c-.008.378.137.75.43.991l1.004.827c.424.35.534.955.26 1.43l-1.298 2.247a1.125 1.125 0 0 1-1.369.491l-1.217-.456c-.355-.133-.75-.072-1.076.124a6.47 6.47 0 0 1-.22.128c-.331.183-.581.495-.644.869l-.213 1.281c-.09.543-.56.94-1.11.94h-2.594c-.55 0-1.019-.398-1.11-.94l-.213-1.281c-.062-.374-.312-.686-.644-.87a6.52 6.52 0 0 1-.22-.127c-.325-.196-.72-.257-1.076-.124l-1.217.456a1.125 1.125 0 0 1-1.369-.49l-1.297-2.247a1.125 1.125 0 0 1 .26-1.431l1.004-.827c.292-.24.437-.613.43-.991a6.932 6.932 0 0 1 0-.255c.007-.38-.138-.751-.43-.992l-1.004-.827a1.125 1.125 0 0 1-.26-1.43l1.297-2.247a1.125 1.125 0 0 1 1.37-.491l1.216.456c.356.133.751.072 1.076-.124.072-.044.146-.086.22-.128.332-.183.582-.495.644-.869l.214-1.28Z" />
                                    <path stroke-linecap="round" stroke-linejoin="round" d="M15 12a3 3 0 1 1-6 0 3 3 0 0 1 6 0Z" />
                                </svg>
                            </button>
                        {/if}
                        {#if p.state !== 'REJECTED'}
                            <button onclick={() => act(`toggle-${p.id}`, () => pm.setEnabled(p.id, p.state === 'DISABLED'))}
                                    disabled={busy === `toggle-${p.id}`}
                                    class="px-3 py-1.5 rounded-lg text-sm font-medium transition-colors disabled:opacity-50 {p.state === 'DISABLED' ? 'bg-emerald-600 hover:bg-emerald-500 text-white' : 'bg-white/10 hover:bg-white/20 text-white'}">
                                {p.state === 'DISABLED' ? 'Enable' : 'Disable'}
                            </button>
                        {/if}
                        {#if p.state !== 'ENABLED'}
                            <button onclick={() => deleteData(p)} disabled={busy === `data-${p.id}`}
                                    class="px-3 py-1.5 rounded-lg text-sm font-medium bg-red-600/20 text-red-300 hover:bg-red-600/40 transition-colors disabled:opacity-50">
                                Delete data
                            </button>
                        {/if}
                        <button onclick={() => uninstall(p, !pendingRemoval(p.id))} disabled={busy === `uninstall-${p.id}`}
                                class="px-3 py-1.5 rounded-lg text-sm font-medium bg-white/5 text-gray-300 hover:bg-white/10 transition-colors disabled:opacity-50">
                            {pendingRemoval(p.id) ? 'Keep' : 'Uninstall'}
                        </button>
                    </div>
                </div>
            </div>
        {/each}
    </div>
</section>

<!-- Waiting in staging -->
{#if pm.staged.length > 0 || (pm.launch && Object.keys(pm.launch.state.stagingProblems).length > 0)}
    <section class="mb-10">
        <h2 class="text-lg font-semibold text-white mb-3">Waiting for the next restart</h2>
        <div class="space-y-2">
            {#each pm.staged as s (s.fileName)}
                <div class="rounded-lg border border-white/10 bg-[#131f2d] px-4 py-3 flex items-center justify-between gap-4">
                    <div class="text-sm">
                        <span class="text-white">{s.name || s.id || s.fileName}</span>
                        <span class="text-gray-400 font-mono ml-2">{s.version}</span>
                        <span class="ml-2 text-xs {s.signed ? 'text-gray-400' : 'text-amber-300'}">{s.signed ? 'with signature' : 'without signature'}</span>
                    </div>
                    <button onclick={() => act(`staged-${s.fileName}`, () => pm.removeStaged(s.fileName))}
                            class="px-3 py-1.5 rounded-lg text-sm bg-white/5 text-gray-300 hover:bg-white/10">Remove</button>
                </div>
            {/each}
            {#each Object.entries(pm.launch?.state.stagingProblems ?? {}) as [file, problems] (file)}
                <div class="rounded-lg border border-red-500/30 bg-red-500/10 px-4 py-3 text-sm text-red-200">
                    <span class="font-mono">{file}</span>: {problems.join('; ')}
                </div>
            {/each}
        </div>
    </section>
{/if}

<!-- Repositories -->
<section class="mb-10">
    <div class="flex items-center justify-between mb-3">
        <h2 class="text-lg font-semibold text-white">Repositories</h2>
        <button onclick={() => pm.fetchRepositories()} class="px-3 py-1.5 rounded-lg text-sm bg-white/10 text-white hover:bg-white/20">Reload</button>
    </div>
    {#if pm.repositoriesLoaded && pm.repositories.length === 0}
        <p class="text-sm text-gray-400">No repository added yet ("Manage plugin repositories").</p>
    {/if}
    <div class="space-y-3">
        {#each pm.repositories as repo (repo.url)}
            <div class="rounded-xl border border-white/10 bg-[#131f2d] overflow-hidden">
                <button class="w-full px-4 py-3 flex items-center justify-between gap-3 text-left hover:bg-white/5"
                        onclick={() => (openRepos = { ...openRepos, [repo.url]: !openRepos[repo.url] })}>
                    <div class="min-w-0">
                        <div class="text-white font-medium">{repo.name || repo.url}</div>
                        <div class="text-xs text-gray-500 font-mono truncate">{repo.url}</div>
                    </div>
                    <div class="flex items-center gap-3 shrink-0 text-xs">
                        {#if repo.error}
                            <span class="text-red-300">not readable</span>
                        {:else}
                            <span class="text-gray-400">{repo.plugins.length} plugin(s)</span>
                        {/if}
                        <svg xmlns="http://www.w3.org/2000/svg" fill="none" viewBox="0 0 24 24" stroke-width="2" stroke="currentColor"
                             class="w-4 h-4 text-gray-400 transition-transform {openRepos[repo.url] ? 'rotate-180' : ''}">
                            <path stroke-linecap="round" stroke-linejoin="round" d="m19.5 8.25-7.5 7.5-7.5-7.5" />
                        </svg>
                    </div>
                </button>
                {#if repo.keyChange}
                    <div class="border-t border-amber-500/30 bg-amber-500/10 px-4 py-3 text-sm space-y-2">
                        <p class="text-amber-200 font-medium">
                            {#if repo.keyChange.state === 'REMOVED'}
                                The catalog names no signing key any more.
                            {:else if repo.keyChange.state === 'ADDED'}
                                The catalog names a signing key now.
                            {:else}
                                The signing key of this repository changed.
                            {/if}
                            Nothing is installed or updated from it until you confirm the change.
                        </p>
                        <p class="text-xs text-gray-300">
                            Trusted until now:
                            <span class="font-mono">{repo.fingerprint ? groupedFingerprint(repo.fingerprint) : 'no key'}</span>
                        </p>
                        <p class="text-xs text-gray-300">
                            Named by the catalog now:
                            <span class="font-mono">{repo.keyChange.fingerprint ? groupedFingerprint(repo.keyChange.fingerprint) : 'no key'}</span>
                        </p>
                        <p class="text-xs text-gray-400">
                            Compare the new fingerprint with the one the authors publish. A changed key can also mean that the
                            repository was taken over. After the change the old key is no longer trusted.
                        </p>
                        <button onclick={() => confirmKey(repo)} disabled={busy === `key-${repo.url}`}
                                class="px-3 py-1.5 rounded-lg text-sm font-medium bg-amber-600 text-white hover:bg-amber-500 disabled:opacity-50">
                            {repo.keyChange.fingerprint ? 'Trust the new key' : 'Continue without key'}
                        </button>
                    </div>
                {/if}
                {#if openRepos[repo.url]}
                    <div class="border-t border-white/10 divide-y divide-white/5">
                        <p class="px-4 py-2 text-xs text-gray-400">
                            Signing key:
                            {#if repo.fingerprint}
                                <span class="font-mono text-gray-300">{groupedFingerprint(repo.fingerprint)}</span>
                            {:else}
                                none, every plugin from it needs your confirmation before it is loaded
                            {/if}
                        </p>
                        {#if repo.error}
                            <p class="px-4 py-3 text-sm text-red-300">{repo.error}</p>
                        {/if}
                        {#each repo.plugins as o (o.id)}
                            <div class="px-4 py-3 flex flex-col md:flex-row md:items-start justify-between gap-3">
                                <div class="min-w-0 text-sm">
                                    <div class="flex flex-wrap items-center gap-2">
                                        <span class="text-white font-medium">{o.name || o.id}</span>
                                        <span class="text-gray-400 font-mono text-xs">{o.latestCompatible ?? 'no compatible version'}</span>
                                        <span class="text-xs px-2 py-0.5 rounded-full border {kindStyle[o.kind]}">{kindLabel[o.kind]}</span>
                                        {#if o.installedVersion}
                                            <span class="text-xs text-emerald-300">installed {o.installedVersion}{o.installedFromHere ? '' : ' (from elsewhere)'}</span>
                                        {/if}
                                    </div>
                                    {#if o.description}<p class="text-gray-300 text-xs mt-1">{o.description}</p>{/if}
                                    {#if o.author}<p class="text-gray-500 text-xs mt-0.5">by {o.author}</p>{/if}
                                    {#if o.permissions.length > 0}
                                        <div class="mt-2 text-xs text-gray-400">
                                            Rights:
                                            {#each o.permissions as perm (perm.key)}
                                                <span class="inline-block mr-2 mt-1 px-1.5 py-0.5 rounded bg-white/5 border border-white/10" title={perm.description ?? ''}>
                                                    {perm.name || perm.key}
                                                </span>
                                            {/each}
                                        </div>
                                    {/if}
                                </div>
                                {#if o.latestCompatible && (!o.installedVersion || o.updateAvailable)}
                                    <button onclick={() => install(o.repository, o.id)} disabled={busy === `install-${o.id}`}
                                            class="px-3 py-1.5 rounded-lg text-sm font-medium bg-indigo-600 text-white hover:bg-indigo-500 disabled:opacity-50 shrink-0">
                                        {busy === `install-${o.id}` ? 'Downloading...' : o.updateAvailable ? 'Update' : 'Install'}
                                    </button>
                                {/if}
                            </div>
                        {/each}
                        {#if !repo.error && repo.plugins.length === 0}
                            <p class="px-4 py-3 text-sm text-gray-400">This repository offers no plugins.</p>
                        {/if}
                    </div>
                {/if}
            </div>
        {/each}
    </div>
</section>

<!-- Manage repositories -->
{#if isRepoModalOpen}
    <div class="fixed inset-0 z-50 flex items-center justify-center p-4">
        <button class="absolute inset-0 w-full h-full bg-black/60 backdrop-blur-sm cursor-default border-none" onclick={() => (isRepoModalOpen = false)} aria-label="Close"></button>
        <div class="relative z-10 bg-[#131f2d] border border-white/10 rounded-2xl shadow-2xl w-full max-w-lg overflow-hidden">
            <div class="px-6 py-4 border-b border-white/10 bg-[#1c2a38] flex justify-between items-center">
                <h2 class="text-xl font-bold text-white">Plugin repositories</h2>
                <button onclick={() => (isRepoModalOpen = false)} class="text-gray-400 hover:text-white text-sm">Close</button>
            </div>
            <div class="p-6 space-y-4 bg-[#0f1924]">
                {#if pm.repositories.length === 0}
                    <p class="text-sm text-gray-400">No repository yet.</p>
                {/if}
                <div class="space-y-2">
                    {#each pm.repositories as repo (repo.url)}
                        {@const blocking = blockingPlugins(repo.url)}
                        <div class="flex items-center justify-between gap-3 rounded-lg border border-white/10 px-3 py-2">
                            <div class="min-w-0">
                                <div class="text-sm text-white truncate">{repo.name || repo.url}</div>
                                <div class="text-xs text-gray-500 font-mono truncate">{repo.url}</div>
                                {#if blocking.length > 0}
                                    <div class="text-xs text-amber-300">Auto update on for: {blocking.join(', ')}</div>
                                {/if}
                            </div>
                            <button aria-label="Remove repository" disabled={blocking.length > 0}
                                    title={blocking.length > 0 ? 'Switch auto update off for its plugins first' : 'Remove'}
                                    onclick={() => removeRepository(repo.url)}
                                    class="p-1.5 rounded text-red-400 hover:bg-red-500/20 disabled:opacity-30 disabled:cursor-not-allowed shrink-0">
                                <svg xmlns="http://www.w3.org/2000/svg" fill="none" viewBox="0 0 24 24" stroke-width="2.5" stroke="currentColor" class="w-4 h-4">
                                    <path stroke-linecap="round" stroke-linejoin="round" d="M6 18 18 6M6 6l12 12" />
                                </svg>
                            </button>
                        </div>
                    {/each}
                </div>
                <form onsubmit={addRepository} class="flex gap-2">
                    <input type="url" bind:value={newRepoUrl} required placeholder="https://example.org/fream-plugins.json"
                           class="flex-1 bg-[#131f2d] border border-white/10 rounded-lg px-3 py-2 text-white text-sm" />
                    <button type="submit" disabled={busy === 'repo-add'}
                            class="px-4 py-2 rounded-lg text-sm font-medium bg-indigo-600 text-white hover:bg-indigo-500 disabled:opacity-50">
                        {busy === 'repo-add' ? 'Checking...' : 'Add'}
                    </button>
                </form>
                {#if repoPreview}
                    <div class="rounded-lg border border-indigo-500/30 bg-indigo-500/10 p-3 space-y-2 text-sm">
                        <div class="text-white font-medium">{repoPreview.name || repoPreview.url}</div>
                        <div class="text-xs text-gray-400">{repoPreview.plugins} plugin(s)</div>
                        {#if repoPreview.fingerprint}
                            <p class="text-xs text-gray-300">Signing key of the repository</p>
                            <p class="font-mono text-xs text-white break-all">{groupedFingerprint(repoPreview.fingerprint)}</p>
                            <p class="text-xs text-gray-400">
                                Compare it with the fingerprint the authors publish. Once trusted, every plugin from this
                                repository must be signed by this key, and a change of the key needs your confirmation.
                            </p>
                        {:else}
                            <p class="text-xs text-amber-300">
                                This repository names no signing key. Every plugin from it needs your confirmation before it is loaded.
                            </p>
                        {/if}
                        <div class="flex gap-2">
                            <button onclick={confirmAddRepository} disabled={busy === 'repo-add'}
                                    class="px-3 py-1.5 rounded-lg text-sm font-medium bg-indigo-600 text-white hover:bg-indigo-500 disabled:opacity-50">
                                {repoPreview.fingerprint ? 'Trust the key and add' : 'Add without key'}
                            </button>
                            <button onclick={() => (repoPreview = null)}
                                    class="px-3 py-1.5 rounded-lg text-sm bg-white/10 text-white hover:bg-white/20">Cancel</button>
                        </div>
                    </div>
                {/if}
                {#if repoError}
                    <p class="text-sm text-red-300">{repoError}</p>
                {/if}
                <p class="text-xs text-gray-500">A repository can only be removed when none of its installed plugins updates automatically.</p>
            </div>
        </div>
    </div>
{/if}

<!-- Upload -->
{#if isUploadOpen}
    <div class="fixed inset-0 z-50 flex items-center justify-center p-4">
        <button class="absolute inset-0 w-full h-full bg-black/60 backdrop-blur-sm cursor-default border-none" onclick={closeUpload} aria-label="Close"></button>
        <div class="relative z-10 bg-[#131f2d] border border-white/10 rounded-2xl shadow-2xl w-full max-w-md overflow-hidden">
            <div class="px-6 py-4 border-b border-white/10 bg-[#1c2a38]"><h2 class="text-xl font-bold text-white">Upload plugin</h2></div>
            <form onsubmit={handleUpload} class="p-6 space-y-4 bg-[#0f1924]">
                <label class="block text-sm text-gray-300">
                    Plugin jar
                    <input type="file" accept=".jar" required class="mt-1.5 block w-full text-sm text-gray-300"
                           onchange={(e) => (uploadJar = (e.currentTarget as HTMLInputElement).files?.[0] ?? null)} />
                </label>
                <label class="block text-sm text-gray-300">
                    Signature (.sig, optional)
                    <input type="file" accept=".sig" class="mt-1.5 block w-full text-sm text-gray-300"
                           onchange={(e) => (uploadSig = (e.currentTarget as HTMLInputElement).files?.[0] ?? null)} />
                </label>
                <p class="text-xs text-gray-400">The plugin is installed at the next restart.</p>
                {#if uploadProgress !== null}
                    <div class="h-1.5 rounded bg-white/10 overflow-hidden"><div class="h-full bg-indigo-500" style="width: {Math.round(uploadProgress * 100)}%"></div></div>
                {/if}
                <div class="flex justify-end gap-3">
                    <button type="button" onclick={closeUpload} class="px-4 py-2 rounded-lg text-sm text-gray-300 hover:bg-white/10">Cancel</button>
                    <button type="submit" disabled={!uploadJar || uploadProgress !== null}
                            class="px-4 py-2 rounded-lg text-sm font-medium bg-indigo-600 text-white hover:bg-indigo-500 disabled:opacity-50">Upload</button>
                </div>
            </form>
        </div>
    </div>
{/if}

<!-- Check before restart -->
{#if checkState}
    <div class="fixed inset-0 z-50 flex items-center justify-center p-4">
        <button class="absolute inset-0 w-full h-full bg-black/60 backdrop-blur-sm cursor-default border-none" onclick={() => { if (!restarting) checkState = null; }} aria-label="Close"></button>
        <div class="relative z-10 bg-[#131f2d] border border-white/10 rounded-2xl shadow-2xl w-full max-w-2xl max-h-[85vh] flex flex-col overflow-hidden">
            <div class="px-6 py-4 border-b border-white/10 bg-[#1c2a38]"><h2 class="text-xl font-bold text-white">Warning</h2></div>
            <div class="p-6 space-y-4 bg-[#0f1924] overflow-y-auto">
                {#if unconfirmed.length === 0}
                    <p class="text-sm text-gray-300">All plugins are signed with a trusted key or confirmed.</p>
                {:else}
                    <p class="text-sm text-gray-300">
                        These plugins have no trusted signature. Only load a plugin if you know where it comes from:
                        it runs with full access to the server. A client part of the level ui or native also runs with
                        the full access of every client that installs it.
                    </p>
                {/if}
                {#each checkRecords as r (r.id)}
                    {@const open = needsConfirmation(r)}
                    <div class="rounded-lg border px-4 py-3 {r.signature === 'SIGNATURE_LOST' || r.signature === 'SIGNATURE_INVALID' ? 'border-red-500/40 bg-red-500/10' : open ? 'border-amber-500/30 bg-amber-500/5' : 'border-white/10'}">
                        <div class="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
                            <div class="text-sm min-w-0">
                                <span class="text-white font-medium">{r.name || r.id}</span>
                                <span class="text-gray-400 font-mono ml-2">{r.version}</span>
                                {#if r.installedNow}<span class="ml-2 text-xs text-indigo-300">new</span>{/if}
                                <p class="text-xs mt-1 {r.signature === 'SIGNED_TRUSTED' ? 'text-gray-400' : 'text-amber-300'}">{signatureLabel[r.signature]}</p>
                                {#if r.signature === 'SIGNATURE_LOST'}
                                    <p class="text-xs text-red-300 mt-1 font-semibold">This plugin was signed by a trusted key before and is not anymore. Somebody may have replaced it.</p>
                                {/if}
                                {#each r.problems as problem (problem)}<p class="text-xs text-red-300 mt-1">{problem}</p>{/each}
                                {#each r.warnings as w (w)}<p class="text-xs text-amber-300 mt-1">{w}</p>{/each}
                            </div>
                            {#if r.signature !== 'SIGNED_TRUSTED'}
                                <div class="flex gap-2 shrink-0">
                                    {#if open}
                                        <button onclick={() => confirmRecord(r.id, true)} disabled={busy === `accept-${r.id}`}
                                                class="px-3 py-1.5 rounded-lg text-sm bg-amber-600 text-white hover:bg-amber-500 disabled:opacity-50">Load anyway</button>
                                    {:else}
                                        <span class="text-xs text-gray-400 self-center">Confirmed</span>
                                        <button onclick={() => confirmRecord(r.id, false)} disabled={busy === `accept-${r.id}`}
                                                class="px-3 py-1.5 rounded-lg text-sm bg-white/10 text-white hover:bg-white/20 disabled:opacity-50">Withdraw</button>
                                    {/if}
                                </div>
                            {/if}
                        </div>
                    </div>
                {/each}
                {#each checkState.warnings as w (w)}<p class="text-sm text-amber-300">{w}</p>{/each}
                {#each Object.entries(checkState.stagingProblems) as [file, problems] (file)}
                    <p class="text-sm text-red-300"><span class="font-mono">{file}</span>: {problems.join('; ')}</p>
                {/each}
                {#if unconfirmed.length > 0}
                    <p class="text-xs text-gray-400">Plugins that are not confirmed stay disabled after the restart.</p>
                {/if}
            </div>
            <div class="px-6 py-4 border-t border-white/10 bg-[#1c2a38] flex justify-end gap-3">
                <button onclick={() => (checkState = null)} disabled={restarting} class="px-4 py-2 rounded-lg text-sm text-gray-300 hover:bg-white/10 disabled:opacity-50">Cancel</button>
                <button onclick={restart} disabled={restarting}
                        class="px-4 py-2 rounded-lg text-sm font-medium bg-indigo-600 text-white hover:bg-indigo-500 disabled:opacity-50">
                    {restarting ? 'Restarting...' : 'Restart now'}
                </button>
            </div>
        </div>
    </div>
{/if}

<!-- Restart waiting -->
{#if serverRestart.active}
    <div class="fixed inset-0 z-[60] flex items-center justify-center p-4">
        <div class="absolute inset-0 bg-black/70 backdrop-blur-sm"></div>
        <div class="relative z-10 bg-[#131f2d] border border-white/10 rounded-2xl shadow-2xl w-full max-w-md overflow-hidden">
            <div class="px-6 py-4 border-b border-white/10 bg-[#1c2a38]"><h2 class="text-xl font-bold text-white">Restarting the server</h2></div>
            <div class="p-6 bg-[#0f1924] flex items-center gap-4">
                <div class="w-8 h-8 shrink-0 rounded-full border-4 border-white/15 border-t-indigo-500 animate-spin" aria-hidden="true"></div>
                <p class="text-sm text-gray-300">Restarting...</p>
            </div>
        </div>
    </div>
{/if}

<!-- Configuration -->
{#if configPlugin}
    <div class="fixed inset-0 z-50 flex items-center justify-center p-4">
        <button class="absolute inset-0 w-full h-full bg-black/60 backdrop-blur-sm cursor-default border-none" onclick={() => (configPlugin = null)} aria-label="Close"></button>
        <div class="relative z-10 bg-[#131f2d] border border-white/10 rounded-2xl shadow-2xl w-full {configPlugin.hasConfigPage ? 'max-w-7xl h-[90vh]' : 'max-w-lg'} flex flex-col overflow-hidden">
            <div class="px-6 py-4 border-b border-white/10 bg-[#1c2a38] flex justify-between items-center">
                <h2 class="text-xl font-bold text-white">{configPlugin.name || configPlugin.id}</h2>
                <button onclick={() => (configPlugin = null)} class="text-gray-400 hover:text-white text-sm">Close</button>
            </div>
            {#if configPlugin.hasConfigPage}
                <iframe bind:this={configFrame} onload={initFrame} src={configPlugin.configPage}
                        title="Configuration of {configPlugin.name || configPlugin.id}" class="flex-1 w-full bg-[#0f1924]"></iframe>
            {:else}
                <form onsubmit={saveConfig} class="p-6 space-y-4 bg-[#0f1924]">
                    {#each configPlugin.settings as s (s.key)}
                        <label class="block text-sm text-gray-300">
                            {s.name || s.key}
                            <input type={s.secret ? 'password' : 'text'} autocomplete="off" bind:value={configValues[s.key]}
                                   placeholder={s.secret ? (s.isSet ? 'Set. Enter a new value to replace it.' : 'Not set') : s.defaultValue}
                                   class="mt-1.5 w-full bg-[#131f2d] border border-white/10 rounded-lg px-4 py-2.5 text-white text-sm focus:outline-none focus:ring-2 focus:ring-indigo-500/50" />
                        </label>
                    {/each}
                    <div class="flex justify-end gap-3">
                        <button type="button" onclick={() => (configPlugin = null)} class="px-4 py-2 rounded-lg text-sm text-gray-300 hover:bg-white/10">Cancel</button>
                        <button type="submit" class="px-4 py-2 rounded-lg text-sm font-medium bg-indigo-600 text-white hover:bg-indigo-500">Save</button>
                    </div>
                </form>
            {/if}
        </div>
    </div>
{/if}
