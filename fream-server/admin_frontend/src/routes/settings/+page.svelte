<script lang="ts">
    /**
     * Settings page with SSO providers
     */
    import {onMount} from 'svelte';
    import {apiFetch} from '$lib/api';
    import {fetchRoles, type Role} from '$lib/roles.svelte';
    import {
        createSettingsManager,
        type SettingItem,
        type SsoProvider,
        type SsoProviderForm
    } from '$lib/settings.svelte';

    const sm = createSettingsManager();
    const SSO_CATEGORY = 'SSO';
    const BASE_URL = import.meta.env?.VITE_API_BASE_URL || '';

    let savingKeys = $state<Record<string, boolean>>({});
    let successKeys = $state<Record<string, boolean>>({});
    let activeCategory = $state<string | null>(null);

    // SSO Modal & Form State
    let showSsoModal = $state(false);
    let isSubmittingSso = $state(false);
    let editingProviderId = $state<string | null>(null);
    let selectedBannerFile = $state<File | null>(null);
    let showSecret = $state(false);

    let ssoForm = $state<SsoProviderForm>(getEmptySsoForm());

    /**
     * Returns a default empty SSO provider form
     * @return SsoProviderForm
     */
    function getEmptySsoForm(): SsoProviderForm {
        return {
            name: '',
            enabled: true,
            openIdEndpoint: '',
            clientId: '',
            clientSecret: '',
            allowNewUsers: true,
            assignDefaultRoles: true,
            requireMappedGroup: false,
            roleMappings: [],
            roleClaim: '',
            additionalScopes: '',
            disableHttpsDiscovery: false,
            disablePushedAuthorization: false,
            doNotValidateEndpoints: false,
            doNotValidateIssuer: false,
            doNotLoadProfile: false,
            schemeOverride: '',
            portOverride: null
        };
    }

    // Roles for the SSO group mappings
    let ssoRoles = $state<Role[]>([]);
    /**
     * Name of a role
     * @param id: string role id
     * @return string name, id if unknown
     */
    function roleName(id: string): string {
        return ssoRoles.find((r) => r.id === id)?.name ?? 'deleted role';
    }

    // What the sandbox for untrusted programs, installers of plugins can do on this server
    type SandboxStatus = { available: boolean; limits: boolean; display: boolean; problems: string[] };
    let sandbox = $state<SandboxStatus | null>(null);

    onMount(async () => {
        apiFetch<SandboxStatus>('/admin/sandbox').then((s) => (sandbox = s)).catch(() => (sandbox = null));
        fetchRoles().then((r) => (ssoRoles = r)).catch(() => (ssoRoles = []));
        await sm.fetchSettings();
        const categories = Object.keys(sm.settingsData);
        if (categories.length > 0 && !activeCategory) {
            activeCategory = categories[0];
        } else if (!activeCategory) {
            activeCategory = SSO_CATEGORY;
        }
    });

    /**
     * Builds the public banner URL for an SSO provider
     * @param mediaId: string | null
     * @return string | null
     */
    function getBannerPreviewUrl(mediaId: string | null): string | null {
        if (!mediaId) return null;
        const cleanBase = BASE_URL.endsWith('/') ? BASE_URL.slice(0, -1) : BASE_URL;
        const prefix = cleanBase.endsWith('/api') ? cleanBase : `${cleanBase}/api`;
        return `${prefix}/sso/banner/${mediaId}`;
    }

    /**
     * Opens the modal to create a new SSO Provider
     */
    function openCreateSsoModal() {
        editingProviderId = null;
        selectedBannerFile = null;
        showSecret = false;
        ssoForm = getEmptySsoForm();
        showSsoModal = true;
    }

    /**
     * Opens the modal to edit an existing SSO Provider
     * @param provider: SsoProvider
     */
    function openEditSsoModal(provider: SsoProvider) {
        editingProviderId = provider.id;
        selectedBannerFile = null;
        showSecret = false;
        ssoForm = {
            name: provider.name ?? '',
            enabled: provider.enabled ?? true,
            openIdEndpoint: provider.openIdEndpoint ?? '',
            clientId: provider.clientId ?? '',
            clientSecret: '',
            allowNewUsers: provider.allowNewUsers ?? true,
            assignDefaultRoles: provider.assignDefaultRoles ?? true,
            requireMappedGroup: provider.requireMappedGroup ?? false,
            roleMappings: (provider.roleMappings ?? []).map((m) => ({ ...m })),
            roleClaim: provider.roleClaim ?? '',
            additionalScopes: provider.additionalScopes ?? '',
            disableHttpsDiscovery: provider.disableHttpsDiscovery ?? false,
            disablePushedAuthorization: provider.disablePushedAuthorization ?? false,
            doNotValidateEndpoints: provider.doNotValidateEndpoints ?? false,
            doNotValidateIssuer: provider.doNotValidateIssuer ?? false,
            doNotLoadProfile: provider.doNotLoadProfile ?? false,
            schemeOverride: provider.schemeOverride ?? '',
            portOverride: provider.portOverride ?? null
        };
        showSsoModal = true;
    }

    /**
     * Submits the create or edit SSO Provider form
     */
    async function handleSsoSubmit() {
        // Editing: an empty secret keeps the saved one
        if (!ssoForm.name.trim() || !ssoForm.openIdEndpoint.trim() || !ssoForm.clientId.trim()
            || (!editingProviderId && !ssoForm.clientSecret.trim())) {
            alert('Please fill in Name, OpenID Endpoint, Client ID and Client Secret');
            return;
        }

        isSubmittingSso = true;
        const res = editingProviderId
            ? await sm.updateSsoProvider(editingProviderId, ssoForm, selectedBannerFile)
            : await sm.createSsoProvider(ssoForm, selectedBannerFile);
        isSubmittingSso = false;

        if (res.success) {
            showSsoModal = false;
        } else if (res.error) {
            alert(res.error);
        }
    }

    /**
     * Toggles the enabled state of an existing SSO Provider directly
     * @param provider: SsoProvider
     */
    async function toggleProviderEnabled(provider: SsoProvider) {
        const updatedForm: SsoProviderForm = {
            name: provider.name,
            enabled: !provider.enabled,
            openIdEndpoint: provider.openIdEndpoint,
            clientId: provider.clientId,
            clientSecret: '',
            allowNewUsers: provider.allowNewUsers ?? true,
            assignDefaultRoles: provider.assignDefaultRoles ?? true,
            requireMappedGroup: provider.requireMappedGroup ?? false,
            roleMappings: (provider.roleMappings ?? []).map((m) => ({ ...m })),
            roleClaim: provider.roleClaim ?? '',
            additionalScopes: provider.additionalScopes ?? '',
            disableHttpsDiscovery: provider.disableHttpsDiscovery,
            disablePushedAuthorization: provider.disablePushedAuthorization,
            doNotValidateEndpoints: provider.doNotValidateEndpoints,
            doNotValidateIssuer: provider.doNotValidateIssuer,
            doNotLoadProfile: provider.doNotLoadProfile,
            schemeOverride: provider.schemeOverride ?? '',
            portOverride: provider.portOverride
        };
        const res = await sm.updateSsoProvider(provider.id, updatedForm);
        if (!res.success && res.error) {
            alert(res.error);
        }
    }

    /**
     * Deletes an SSO Provider after confirmation
     * @param provider: SsoProvider
     */
    async function handleDeleteProvider(provider: SsoProvider) {
        if (!confirm(`Are you sure you want to delete the SSO Provider "${provider.name}"?`)) return;
        const res = await sm.deleteSsoProvider(provider.id);
        if (!res.success && res.error) {
            alert(res.error);
        }
    }

    /**
     * Handles file input changes for the provider banner
     * @param e: Event
     */
    function handleBannerSelect(e: Event) {
        const target = e.target as HTMLInputElement;
        selectedBannerFile = target.files && target.files.length > 0 ? target.files[0] : null;
    }

    /**
     * Handles saving a setting value
     * @param key: string key of the setting to save
     * @param value: string new value of the setting
     */
    async function handleSave(key: string, value: string) {
        savingKeys[key] = true;
        const res = await sm.saveSetting(key, value);
        savingKeys[key] = false;

        if (res.success) {
            successKeys[key] = true;
            setTimeout(() => {
                successKeys[key] = false;
            }, 2000);
        } else if (res.error) {
            alert(res.error);
        }
    }

    /**
     * Saves a new secret, an empty field keeps the old one or clears it
     * @param item: SettingItem
     * @param clear: boolean
     */
    async function saveSecret(item: SettingItem, clear: boolean) {
        if (!clear && !item.value) return;
        if (clear && !confirm(`Remove the value of "${item.name}"?`)) return;
        const value = clear ? '' : item.value;
        await handleSave(item.key, value);
        item.isSet = value !== '';
        item.value = '';
    }

    /**
     * Resets a setting item to its default value if defined
     * @param item: SettingItem setting item to reset
     */
    function resetToDefault(item: SettingItem) {
        if (item.defaultValue !== undefined) {
            item.value = item.defaultValue;
        }
    }

    /**
     * Checks if a setting item is a boolean type based on its value or default value
     * @param item: SettingItem setting item to check
     */
    function isBooleanSetting(item: SettingItem): boolean {
        if (item.secret) return false;
        const val = String(item.value ?? '').toLowerCase();
        const defVal = String(item.defaultValue ?? '').toLowerCase();
        return val === 'true' || val === 'false' || defVal === 'true' || defVal === 'false';
    }

    /**
     * Toggles the boolean value of a setting item and saves the change
     * @param item: SettingItem setting item to toggle
     */
    async function toggleBoolean(item: SettingItem) {
        const currentBool = String(item.value).toLowerCase() === 'true';
        item.value = (!currentBool).toString();
        await handleSave(item.key, item.value);
    }
</script>

<div class="space-y-8">
    <div class="flex justify-between items-center">
        <div>
            <h1 class="text-3xl font-bold text-white tracking-tight">Settings</h1>
            <p class="text-gray-400 mt-1">Configure system variables, API integrations, SSO authentication and library preferences</p>
        </div>
    </div>

    {#if sandbox}
        <div class="bg-[#131f2d] border border-white/10 rounded-xl p-4 text-sm">
            <div class="flex flex-wrap items-center gap-x-6 gap-y-2">
                <span class="font-semibold text-gray-200">Sandbox</span>
                <span class={sandbox.available ? 'text-emerald-400' : 'text-red-400'}>{sandbox.available ? 'Available' : 'Not available'}</span>
                <span class={sandbox.limits ? 'text-emerald-400' : 'text-amber-400'}>Limits {sandbox.limits ? 'possible' : 'not possible'}</span>
                <span class={sandbox.display ? 'text-emerald-400' : 'text-amber-400'}>Display {sandbox.display ? 'possible' : 'not possible'}</span>
            </div>
            {#if sandbox.problems.length > 0}
                <ul class="mt-2 text-xs text-gray-400 list-disc pl-5 space-y-0.5">
                    {#each sandbox.problems as problem}<li>{problem}</li>{/each}
                </ul>
            {/if}
            <p class="mt-2 text-xs text-gray-500">Plugins run untrusted programs, such as installers, only in this sandbox. The documentation lists what a server needs.</p>
        </div>
    {/if}

    {#if sm.isLoading}
        <div class="flex justify-center py-20">
            <div class="animate-spin rounded-full h-10 w-10 border-t-2 border-b-2 border-indigo-500"></div>
        </div>
    {:else}
        <div class="border-b border-white/10 flex gap-2 sm:gap-6 overflow-x-auto pb-0.5 scrollbar-none">
            {#each Object.keys(sm.settingsData) as categoryName}
                <button
                        type="button"
                        onclick={() => activeCategory = categoryName}
                        class="pb-3 px-1 text-sm font-medium transition-all relative whitespace-nowrap flex items-center gap-2 border-b-2
                    {activeCategory === categoryName
                        ? 'text-indigo-400 border-indigo-500 font-bold'
                        : 'text-gray-400 hover:text-gray-200 border-transparent'}"
                >
                    <span>{categoryName}</span>
                    <span class="text-[11px] font-mono px-2 py-0.5 rounded-full bg-white/5 border border-white/5 text-gray-400">
                        {Object.keys(sm.settingsData[categoryName]).length}
                    </span>
                </button>
            {/each}

            <button
                    type="button"
                    onclick={() => activeCategory = SSO_CATEGORY}
                    class="pb-3 px-1 text-sm font-medium transition-all relative whitespace-nowrap flex items-center gap-2 border-b-2
                {activeCategory === SSO_CATEGORY
                    ? 'text-indigo-400 border-indigo-500 font-bold'
                    : 'text-gray-400 hover:text-gray-200 border-transparent'}"
            >
                <span>SSO Authentication</span>
                <span class="text-[11px] font-mono px-2 py-0.5 rounded-full bg-white/5 border border-white/5 text-gray-400">
                    {sm.ssoProviders.length}
                </span>
            </button>
        </div>

        {#if activeCategory === SSO_CATEGORY}
            <div class="bg-[#131f2d] rounded-xl border border-white/10 overflow-hidden shadow-sm">
                <div class="bg-[#1c2a38] px-6 py-4 border-b border-white/10 flex items-center justify-between">
                    <div>
                        <h2 class="text-sm font-bold text-indigo-400 uppercase tracking-wider">SSO (OpenID Connect) Providers</h2>
                        <p class="text-xs text-gray-400 mt-0.5">Manage external authentication providers like Authelia, Authentik, Keycloak or Google</p>
                    </div>
                    <button
                            type="button"
                            onclick={openCreateSsoModal}
                            class="px-4 py-2 rounded-lg text-sm font-medium bg-indigo-600 hover:bg-indigo-500 text-white shadow-lg shadow-indigo-500/20 transition-all flex items-center gap-2"
                    >
                        <span>+ Add Provider</span>
                    </button>
                </div>

                <div class="p-6 space-y-4 bg-[#0f1924]">
                    {#if sm.ssoProviders.length === 0}
                        <div class="text-center py-12 border border-dashed border-white/10 rounded-xl">
                            <p class="text-gray-400 text-sm">No SSO providers configured yet</p>
                        </div>
                    {:else}
                        {#each sm.ssoProviders as provider (provider.id)}
                            {@const bannerUrl = getBannerPreviewUrl(provider.bannerMediaId)}
                            <div class="flex flex-col lg:flex-row lg:items-center justify-between gap-4 bg-[#131f2d] p-5 rounded-lg border border-white/5 hover:border-white/10 transition-colors">
                                <div class="flex flex-col sm:flex-row sm:items-center gap-4 flex-1">
                                    {#if bannerUrl}
                                        <div class="w-36 h-14 rounded-lg overflow-hidden bg-[#0f1924] border border-white/10 shrink-0 flex items-center justify-center">
                                            <img src={bannerUrl} alt={provider.name} class="w-full h-full object-cover" />
                                        </div>
                                    {:else}
                                        <div class="w-36 h-14 rounded-lg bg-[#0f1924] border border-white/10 shrink-0 flex items-center justify-center text-xs text-gray-500 font-mono">
                                            No Banner
                                        </div>
                                    {/if}

                                    <div class="space-y-1">
                                        <div class="flex items-center gap-2.5">
                                            <span class="text-base font-bold text-white">{provider.name}</span>
                                            <span class="text-[11px] font-mono px-2 py-0.5 rounded-full border {provider.enabled ? 'bg-emerald-500/10 text-emerald-400 border-emerald-500/30' : 'bg-gray-500/10 text-gray-400 border-white/10'}">
                                                {provider.enabled ? 'Enabled' : 'Disabled'}
                                            </span>
                                            {#each provider.roleMappings ?? [] as m (m.group + m.roleId)}
                                                <span class="text-[11px] font-mono px-2 py-0.5 rounded bg-indigo-500/10 text-indigo-300 border border-indigo-500/20">
                                                    {m.group} &rarr; {roleName(m.roleId)}
                                                </span>
                                            {/each}
                                            {#if !(provider.allowNewUsers ?? true)}
                                                <span class="text-[11px] font-mono px-2 py-0.5 rounded bg-amber-500/10 text-amber-300 border border-amber-500/20">no new users</span>
                                            {/if}
                                        </div>
                                        <p class="text-xs font-mono text-gray-400">{provider.openIdEndpoint}</p>
                                        <p class="text-xs text-gray-500">
                                            Button Preview: <span class="text-gray-300 font-medium">Log In via {provider.name}</span>
                                        </p>
                                    </div>
                                </div>

                                <div class="flex flex-wrap items-center gap-2 shrink-0">
                                    <!-- svelte-ignore a11y_consider_explicit_label -->
                                    <button
                                            type="button"
                                            onclick={() => toggleProviderEnabled(provider)}
                                            title={provider.enabled ? 'Disable Provider' : 'Enable Provider'}
                                            class="relative inline-flex h-6 w-11 shrink-0 cursor-pointer rounded-full border-2 border-transparent transition-colors duration-200 ease-in-out mr-2
                                        {provider.enabled ? 'bg-indigo-600' : 'bg-white/10'}"
                                            role="switch"
                                            aria-checked={provider.enabled}
                                    >
                                        <span
                                                class="pointer-events-none inline-block h-5 w-5 transform rounded-full bg-white shadow ring-0 transition duration-200 ease-in-out
                                            {provider.enabled ? 'translate-x-5' : 'translate-x-0'}"
                                        ></span>
                                    </button>

                                    {#if provider.bannerMediaId}
                                        <button
                                                type="button"
                                                onclick={() => sm.removeSsoBanner(provider.id)}
                                                class="px-3 py-2 rounded-lg text-xs font-medium bg-white/5 hover:bg-white/10 text-gray-300 transition-colors"
                                        >
                                            Remove Banner
                                        </button>
                                    {/if}

                                    <button
                                            type="button"
                                            onclick={() => openEditSsoModal(provider)}
                                            class="px-4 py-2 rounded-lg text-xs font-medium bg-indigo-600/20 hover:bg-indigo-600/30 text-indigo-300 border border-indigo-500/30 transition-colors"
                                    >
                                        Edit
                                    </button>

                                    <button
                                            type="button"
                                            onclick={() => handleDeleteProvider(provider)}
                                            class="px-3 py-2 rounded-lg text-xs font-medium bg-red-500/10 hover:bg-red-500/20 text-red-400 border border-red-500/20 transition-colors"
                                    >
                                        Delete
                                    </button>
                                </div>
                            </div>
                        {/each}
                    {/if}
                </div>
            </div>

        {:else if activeCategory && sm.settingsData[activeCategory]}
            {@const categorySettings = sm.settingsData[activeCategory]}
            <div class="bg-[#131f2d] rounded-xl border border-white/10 overflow-hidden shadow-sm">
                <div class="bg-[#1c2a38] px-6 py-4 border-b border-white/10 flex items-center justify-between">
                    <h2 class="text-sm font-bold text-indigo-400 uppercase tracking-wider">{activeCategory}</h2>
                    <span class="text-xs text-gray-500 font-mono">{Object.keys(categorySettings).length} Keys</span>
                </div>

                <div class="p-6 space-y-4 bg-[#0f1924]">
                    {#each Object.values(categorySettings) as setting}
                        {@const item = setting as SettingItem}
                        {@const isSaving = savingKeys[item.key]}
                        {@const isSaved = successKeys[item.key]}
                        {@const isBool = isBooleanSetting(item)}

                        <div class="flex flex-col lg:flex-row lg:items-center justify-between gap-4 bg-[#131f2d] p-4 rounded-lg border border-white/5 hover:border-white/10 transition-colors">

                            <div class="flex-1 space-y-2">
                                <div class="flex items-center gap-2">
                                    <label for={item.key} class="block text-sm font-semibold text-gray-200">
                                        {item.name}
                                    </label>
                                    <span class="text-[10px] font-mono bg-white/5 text-gray-400 px-2 py-0.5 rounded border border-white/5">
                                        {item.key}
                                    </span>
                                </div>

                                {#if isBool}
                                    <div class="flex items-center gap-3 pt-1">
                                        <!-- svelte-ignore a11y_consider_explicit_label -->
                                        <button
                                                type="button"
                                                onclick={() => toggleBoolean(item)}
                                                disabled={isSaving}
                                                class="relative inline-flex h-6 w-11 shrink-0 cursor-pointer rounded-full border-2 border-transparent transition-colors duration-200 ease-in-out focus:outline-none focus:ring-2 focus:ring-indigo-500/50 disabled:opacity-50
                                            {String(item.value).toLowerCase() === 'true' ? 'bg-indigo-600' : 'bg-white/10'}"
                                                role="switch"
                                                aria-checked={String(item.value).toLowerCase() === 'true'}
                                        >
                                            <span
                                                    class="pointer-events-none inline-block h-5 w-5 transform rounded-full bg-white shadow ring-0 transition duration-200 ease-in-out
                                                {String(item.value).toLowerCase() === 'true' ? 'translate-x-5' : 'translate-x-0'}"
                                            ></span>
                                        </button>
                                        <span class="text-xs font-mono text-gray-300">
                                            {String(item.value).toLowerCase() === 'true' ? 'Enabled (true)' : 'Disabled (false)'}
                                        </span>
                                    </div>
                                {:else if item.secret}
                                    <div class="relative">
                                        <input
                                                id={item.key}
                                                type="password"
                                                autocomplete="off"
                                                bind:value={item.value}
                                                placeholder={item.isSet ? 'Set. Enter a new value to replace it.' : 'Not set'}
                                                class="w-full p-2.5 bg-[#0f1924] border border-white/10 rounded-lg text-white font-mono text-sm focus:ring-2 focus:ring-indigo-500/50 focus:border-indigo-500 outline-none transition-all"
                                        />
                                    </div>
                                    <p class="text-xs text-gray-500">Secret: the server never shows the value, plugins cannot read it.</p>
                                {:else}
                                    <div class="relative">
                                        <input
                                                id={item.key}
                                                type="text"
                                                bind:value={item.value}
                                                placeholder={item.defaultValue}
                                                class="w-full p-2.5 bg-[#0f1924] border border-white/10 rounded-lg text-white font-mono text-sm focus:ring-2 focus:ring-indigo-500/50 focus:border-indigo-500 outline-none transition-all"
                                        />
                                    </div>
                                {/if}

                                {#if item.defaultValue !== undefined && !item.secret}
                                    <p class="text-xs text-gray-500">
                                        Default: <span class="font-mono text-gray-400">{item.defaultValue}</span>
                                    </p>
                                {/if}
                            </div>

                            <div class="flex items-center gap-2 lg:self-center shrink-0">
                                {#if item.secret && item.isSet}
                                    <button
                                            type="button"
                                            onclick={() => saveSecret(item, true)}
                                            class="text-xs text-red-400 hover:text-red-300 px-3 py-2 bg-white/5 hover:bg-white/10 rounded-lg transition-colors"
                                    >
                                        Remove
                                    </button>
                                {/if}
                                {#if !item.secret && item.defaultValue !== undefined && item.value !== item.defaultValue}
                                    <button
                                            type="button"
                                            onclick={() => resetToDefault(item)}
                                            class="text-xs text-gray-400 hover:text-white px-3 py-2 bg-white/5 hover:bg-white/10 rounded-lg transition-colors"
                                            title="Reset value to default"
                                    >
                                        Reset
                                    </button>
                                {/if}

                                {#if !isBool}
                                    <button
                                            type="button"
                                            onclick={() => item.secret ? saveSecret(item, false) : handleSave(item.key, item.value)}
                                            disabled={isSaving || (item.secret && !item.value)}
                                            class="w-full lg:w-auto px-5 py-2.5 rounded-lg text-sm font-medium transition-all flex items-center justify-center gap-2 min-w-22.5
                                        {isSaved
                                            ? 'bg-emerald-500/20 text-emerald-400 border border-emerald-500/30'
                                            : 'bg-indigo-600 hover:bg-indigo-500 text-white shadow-lg shadow-indigo-500/20 disabled:opacity-50'}"
                                    >
                                        {#if isSaving}
                                            <div class="w-4 h-4 border-2 border-white/30 border-t-white rounded-full animate-spin"></div>
                                        {:else if isSaved}
                                            <svg xmlns="http://www.w3.org/2000/svg" fill="none" viewBox="0 0 24 24" stroke-width="2" stroke="currentColor" class="w-4 h-4">
                                                <path stroke-linecap="round" stroke-linejoin="round" d="M4.5 12.75l6 6 9-13.5" />
                                            </svg>
                                            <span>Saved</span>
                                        {:else}
                                            <span>Save</span>
                                        {/if}
                                    </button>
                                {/if}
                            </div>

                        </div>
                    {/each}
                </div>
            </div>
        {/if}
    {/if}
</div>

<!-- SSO provider modal -->
{#if showSsoModal}
    <div class="fixed inset-0 z-50 flex items-center justify-center bg-black/70 backdrop-blur-sm p-4 overflow-y-auto">
        <div class="bg-[#131f2d] border border-white/10 rounded-2xl max-w-2xl w-full overflow-hidden shadow-2xl my-8">
            <div class="bg-[#1c2a38] px-6 py-4 border-b border-white/10 flex items-center justify-between">
                <h3 class="text-base font-bold text-white">
                    {editingProviderId ? `Edit SSO Provider: ${ssoForm.name}` : 'Create New SSO Provider'}
                </h3>
                <button
                        type="button"
                        onclick={() => showSsoModal = false}
                        class="text-gray-400 hover:text-white text-sm"
                >
                    ✕
                </button>
            </div>

            <div class="p-6 space-y-6 max-h-[80vh] overflow-y-auto bg-[#0f1924]">
                <div class="grid grid-cols-1 sm:grid-cols-2 gap-4">
                    <div>
                        <label for="sso-name" class="block text-xs font-semibold text-gray-300 uppercase mb-1.5">Provider Name *</label>
                        <input
                                id="sso-name"
                                type="text"
                                bind:value={ssoForm.name}
                                placeholder="Authelia"
                                class="w-full p-2.5 bg-[#131f2d] border border-white/10 rounded-lg text-white text-sm focus:border-indigo-500 outline-none"
                        />
                    </div>
                </div>

                <div class="space-y-4 pt-2 border-t border-white/10">
                    <div>
                        <label for="sso-role-claim" class="block text-xs font-semibold text-gray-300 uppercase mb-1.5">Role Claim</label>
                        <input
                                id="sso-role-claim"
                                type="text"
                                bind:value={ssoForm.roleClaim}
                                placeholder="groups"
                                class="w-full p-2.5 bg-[#131f2d] border border-white/10 rounded-lg text-white font-mono text-sm focus:border-indigo-500 outline-none"
                        />
                        <p class="text-[11px] text-gray-500 mt-1 leading-relaxed">
                            Value in the OpenID response to check for roles. The first element is the claim type, subsequent values parse nested JSON. Use <code class="text-gray-300">\.</code> to denote a literal <code class="text-gray-300">.</code> (expects a list of strings).<br />
                            For Keycloak: <code class="text-gray-300">realm_access.roles</code> (or <code class="text-gray-300">resource_access.&gt;clientId&lt;.roles</code>). For Authelia: <code class="text-gray-300">groups</code>.
                        </p>
                    </div>

                    <div>
                        <label for="sso-additional-scopes" class="block text-xs font-semibold text-gray-300 uppercase mb-1.5">Request Additional Scopes</label>
                        <textarea
                                id="sso-additional-scopes"
                                rows="3"
                                bind:value={ssoForm.additionalScopes}
                                placeholder={"groups\nroles"}
                                class="w-full p-2.5 bg-[#131f2d] border border-white/10 rounded-lg text-white font-mono text-sm focus:border-indigo-500 outline-none resize-y"
                        ></textarea>
                        <p class="text-[11px] text-gray-500 mt-1 leading-relaxed">
                            Specify additional scopes to include in the OIDC request. One scope per line. For some OIDC providers (e.g. Authelia), <code class="text-gray-300">groups</code> is required in order to validate group membership in the role claim. Leave blank to only request the default scopes (<code class="text-gray-300">openid profile email</code>).
                        </p>
                    </div>
                </div>

                <div class="space-y-3 pt-2 border-t border-white/10">
                    <span class="block text-xs font-semibold text-gray-300 uppercase">Group &rarr; Fream role</span>
                    <p class="text-[11px] text-gray-500 leading-relaxed">
                        Groups from the role claim (compared ignoring case) give these roles. They are synced at every login:
                        a group that is gone takes its role away. Roles given by hand stay.
                    </p>
                    {#each ssoForm.roleMappings as mapping, i (i)}
                        <div class="flex gap-2">
                            <input type="text" bind:value={mapping.group} placeholder="fream-admins"
                                   class="flex-1 p-2 bg-[#131f2d] border border-white/10 rounded-lg text-white font-mono text-sm" />
                            <select bind:value={mapping.roleId} class="flex-1 p-2 bg-[#131f2d] border border-white/10 rounded-lg text-white text-sm">
                                {#each ssoRoles as role (role.id)}
                                    <option value={role.id} disabled={!role.assignable}>{role.name}</option>
                                {/each}
                            </select>
                            <button type="button" class="px-2 text-gray-400 hover:text-red-300 text-sm"
                                    onclick={() => (ssoForm.roleMappings = ssoForm.roleMappings.filter((_, j) => j !== i))}>Remove</button>
                        </div>
                    {/each}
                    <button type="button" class="px-3 py-1.5 rounded-lg text-sm bg-white/10 text-white hover:bg-white/20"
                            onclick={() => (ssoForm.roleMappings = [...ssoForm.roleMappings, { group: '', roleId: ssoRoles.find((r) => r.assignable && !r.adminRole)?.id ?? '' }])}>
                        Add mapping
                    </button>
                    <label class="flex items-center gap-2 text-sm text-gray-300">
                        <input type="checkbox" bind:checked={ssoForm.allowNewUsers} />
                        New users may sign up through this provider
                    </label>
                    <label class="flex items-center gap-2 text-sm text-gray-300">
                        <input type="checkbox" bind:checked={ssoForm.assignDefaultRoles} />
                        New users get the default roles (Roles page: "assign to new users")
                    </label>
                    <label class="flex items-center gap-2 text-sm text-gray-300">
                        <input type="checkbox" bind:checked={ssoForm.requireMappedGroup} />
                        Only users with at least one mapped group may log in
                    </label>
                </div>

                <div>
                    <label for="sso-endpoint" class="block text-xs font-semibold text-gray-300 uppercase mb-1.5">OpenID Discovery Endpoint *</label>
                    <input
                            id="sso-endpoint"
                            type="text"
                            bind:value={ssoForm.openIdEndpoint}
                            placeholder="https://auth.google.com"
                            class="w-full p-2.5 bg-[#131f2d] border border-white/10 rounded-lg text-white font-mono text-sm focus:border-indigo-500 outline-none"
                    />
                </div>

                <div class="grid grid-cols-1 sm:grid-cols-2 gap-4">
                    <div>
                        <label for="sso-client-id" class="block text-xs font-semibold text-gray-300 uppercase mb-1.5">OpenID Client ID *</label>
                        <input
                                id="sso-client-id"
                                type="text"
                                bind:value={ssoForm.clientId}
                                placeholder="fream-client"
                                class="w-full p-2.5 bg-[#131f2d] border border-white/10 rounded-lg text-white font-mono text-sm focus:border-indigo-500 outline-none"
                        />
                    </div>

                    <div>
                        <label for="sso-client-secret" class="block text-xs font-semibold text-gray-300 uppercase mb-1.5">OpenID Client Secret *</label>
                        <div class="relative flex items-center">
                            <input
                                    id="sso-client-secret"
                                    type={showSecret ? 'text' : 'password'}
                                    bind:value={ssoForm.clientSecret}
                                    placeholder={editingProviderId ? 'Saved. Enter a new secret to replace it.' : ''}
                                    class="w-full p-2.5 pr-14 bg-[#131f2d] border border-white/10 rounded-lg text-white font-mono text-sm focus:border-indigo-500 outline-none"
                            />
                            <button
                                    type="button"
                                    onclick={() => showSecret = !showSecret}
                                    class="absolute right-2.5 text-xs text-gray-400 hover:text-white font-mono"
                            >
                                {showSecret ? 'Hide' : 'Show'}
                            </button>
                        </div>
                    </div>
                </div>

                <div class="bg-[#131f2d] p-4 rounded-lg border border-white/5 space-y-2">
                    <label for="sso-banner-file" class="block text-xs font-semibold text-gray-300 uppercase">Login Banner Image (Optional)</label>
                    <input
                            id="sso-banner-file"
                            type="file"
                            accept="image/*"
                            onchange={handleBannerSelect}
                            class="block w-full text-xs text-gray-400 file:mr-4 file:py-2 file:px-4 file:rounded-lg file:border-0 file:text-xs file:font-semibold file:bg-indigo-600/20 file:text-indigo-300 hover:file:bg-indigo-600/30"
                    />
                    <p class="text-[11px] text-gray-500">Displayed on the login button alongside "Log In via {ssoForm.name || 'Provider'}".</p>
                </div>

                <div class="grid grid-cols-1 sm:grid-cols-2 gap-4 pt-2 border-t border-white/10">
                    <div>
                        <label for="sso-scheme" class="block text-xs font-semibold text-gray-300 uppercase mb-1.5">Scheme Override</label>
                        <input
                                id="sso-scheme"
                                type="text"
                                bind:value={ssoForm.schemeOverride}
                                placeholder="https"
                                class="w-full p-2.5 bg-[#131f2d] border border-white/10 rounded-lg text-white font-mono text-sm focus:border-indigo-500 outline-none"
                        />
                        <p class="text-[11px] text-gray-500 mt-1">Force redirects to use a specific scheme (e.g. https).</p>
                    </div>

                    <div>
                        <label for="sso-port" class="block text-xs font-semibold text-gray-300 uppercase mb-1.5">Port Override</label>
                        <input
                                id="sso-port"
                                type="number"
                                bind:value={ssoForm.portOverride}
                                placeholder="443"
                                class="w-full p-2.5 bg-[#131f2d] border border-white/10 rounded-lg text-white font-mono text-sm focus:border-indigo-500 outline-none"
                        />
                        <p class="text-[11px] text-gray-500 mt-1">Override incorrect redirect ports if behind a proxy.</p>
                    </div>
                </div>

                <div class="space-y-3 pt-2 border-t border-white/10">
                    <h4 class="text-xs font-bold text-indigo-400 uppercase tracking-wider">Compatibility & Security Flags</h4>

                    <label class="flex items-start gap-3 bg-[#131f2d] p-3 rounded-lg border border-white/5 cursor-pointer">
                        <input type="checkbox" bind:checked={ssoForm.enabled} class="mt-1 rounded border-white/20 bg-[#0f1924] text-indigo-600" />
                        <div>
                            <span class="block text-sm font-medium text-white">Enable Provider</span>
                            <span class="text-xs text-gray-400">Allow users to log in with this SSO provider.</span>
                        </div>
                    </label>

                    <label class="flex items-start gap-3 bg-[#131f2d] p-3 rounded-lg border border-white/5 cursor-pointer">
                        <input type="checkbox" bind:checked={ssoForm.disableHttpsDiscovery} class="mt-1 rounded border-white/20 bg-[#0f1924] text-indigo-600" />
                        <div>
                            <span class="block text-sm font-medium text-white">Disable OpenID HTTPS Discovery (Insecure)</span>
                            <span class="text-xs text-gray-400">Allow HTTP endpoints when fetching the OpenID discovery document.</span>
                        </div>
                    </label>

                    <label class="flex items-start gap-3 bg-[#131f2d] p-3 rounded-lg border border-white/5 cursor-pointer">
                        <input type="checkbox" bind:checked={ssoForm.disablePushedAuthorization} class="mt-1 rounded border-white/20 bg-[#0f1924] text-indigo-600" />
                        <div>
                            <span class="block text-sm font-medium text-white">Disable Pushed Authorization (Insecure)</span>
                            <span class="text-xs text-gray-400">May be needed for Authelia. Skips PAR and uses standard authorization URL parameters.</span>
                        </div>
                    </label>

                    <label class="flex items-start gap-3 bg-[#131f2d] p-3 rounded-lg border border-white/5 cursor-pointer">
                        <input type="checkbox" bind:checked={ssoForm.doNotValidateEndpoints} class="mt-1 rounded border-white/20 bg-[#0f1924] text-indigo-600" />
                        <div>
                            <span class="block text-sm font-medium text-white">Do Not Validate OpenID Endpoints (Insecure)</span>
                            <span class="text-xs text-gray-400">May be required for Google OpenID where token/auth hosts differ from the issuer host.</span>
                        </div>
                    </label>

                    <label class="flex items-start gap-3 bg-[#131f2d] p-3 rounded-lg border border-white/5 cursor-pointer">
                        <input type="checkbox" bind:checked={ssoForm.doNotValidateIssuer} class="mt-1 rounded border-white/20 bg-[#0f1924] text-indigo-600" />
                        <div>
                            <span class="block text-sm font-medium text-white">Do Not Validate OpenID Issuer Name (Insecure)</span>
                            <span class="text-xs text-gray-400">Skips checking whether the token "iss" claim matches the configured OpenID endpoint.</span>
                        </div>
                    </label>

                    <label class="flex items-start gap-3 bg-[#131f2d] p-3 rounded-lg border border-white/5 cursor-pointer">
                        <input type="checkbox" bind:checked={ssoForm.doNotLoadProfile} class="mt-1 rounded border-white/20 bg-[#0f1924] text-indigo-600" />
                        <div>
                            <span class="block text-sm font-medium text-gray-200">Do Not Load Profile Information</span>
                            <span class="text-xs text-gray-400">May be required for Cloudflare OpenID. Uses ID token claims only without calling userinfo.</span>
                        </div>
                    </label>
                </div>
            </div>

            <div class="bg-[#1c2a38] px-6 py-4 border-t border-white/10 flex justify-end gap-3">
                <button
                        type="button"
                        onclick={() => showSsoModal = false}
                        class="px-4 py-2 rounded-lg text-sm font-medium text-gray-300 hover:text-white bg-white/5 hover:bg-white/10 transition-colors"
                >
                    Cancel
                </button>
                <button
                        type="button"
                        onclick={handleSsoSubmit}
                        disabled={isSubmittingSso}
                        class="px-5 py-2 rounded-lg text-sm font-medium bg-indigo-600 hover:bg-indigo-500 text-white shadow-lg shadow-indigo-500/20 disabled:opacity-50 transition-all"
                >
                    {isSubmittingSso ? 'Saving...' : (editingProviderId ? 'Save Changes' : 'Create Provider')}
                </button>
            </div>
        </div>
    </div>
{/if}