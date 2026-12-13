<script lang="ts">
    /**
     * Login page with password and SSO
     */
    import {onMount} from 'svelte';
    import '../../app.css';
    import {createAuthManager, getSsoBannerUrl} from '$lib/auth.svelte';

    const auth = createAuthManager();

    let username = $state('');
    let password = $state('');
    let errorMessage = $state('');
    let isLoading = $state(false);
    let activeSsoProviderId = $state<string | null>(null);
    let failedBanners = $state<Record<string, boolean>>({});

    onMount(async () => {
        await auth.fetchPublicSsoProviders();
    });

    /**
     * Logs in with name and password
     * @param event: Event form submit
     */
    async function handleLogin(event: Event) {
        event.preventDefault();
        isLoading = true;
        errorMessage = '';

        const res = await auth.login(username, password);
        if (!res.success && res.error) {
            errorMessage = res.error;
        }

        isLoading = false;
    }

    /**
     * Starts the SSO login
     * @param providerId: string provider id
     */
    async function handleSsoClick(providerId: string) {
        isLoading = true;
        activeSsoProviderId = providerId;
        errorMessage = '';

        const res = await auth.startSsoLogin(providerId);

        if (!res.success && res.error) {
            errorMessage = res.error;
            isLoading = false;
            activeSsoProviderId = null;
        }
    }
</script>


<div class="min-h-[80vh] flex items-center justify-center p-4">
    <div class="max-w-md w-full bg-[#131f2d] p-8 rounded-2xl shadow-2xl border border-white/10">
        <h2 class="text-2xl font-bold text-center text-white mb-2 tracking-wide">Fream Admin Center</h2>
        <p class="text-sm text-gray-400 text-center mb-8">Manage your Fream Instance</p>

        {#if errorMessage}
            <div class="bg-red-500/10 border border-red-500/20 text-red-400 px-4 py-3 rounded-lg mb-6 text-sm flex items-center gap-2">
                <svg xmlns="http://www.w3.org/2000/svg" fill="none" viewBox="0 0 24 24" stroke-width="1.5" stroke="currentColor" class="w-5 h-5 shrink-0">
                    <path stroke-linecap="round" stroke-linejoin="round" d="M12 9v3.75m9-.75a9 9 0 11-18 0 9 9 0 0118 0zm-9 3.75h.008v.008H12v-.008z" />
                </svg>
                <span>{errorMessage}</span>
            </div>
        {/if}

        <form onsubmit={handleLogin} class="space-y-5">
            <div>
                <!-- svelte-ignore a11y_label_has_associated_control -->
                <label class="block text-xs uppercase text-gray-400 font-bold mb-1.5 tracking-wider">Username</label>
                <input
                        type="text"
                        id="username"
                        bind:value={username}
                        required
                        disabled={isLoading}
                        class="w-full bg-[#0f1924] border border-white/10 rounded-lg p-3 text-white placeholder-gray-500 outline-none focus:border-indigo-500 focus:ring-1 focus:ring-indigo-500 transition-all text-sm disabled:opacity-50"
                        placeholder="Enter username"
                />
            </div>

            <div>
                <!-- svelte-ignore a11y_label_has_associated_control -->
                <label class="block text-xs uppercase text-gray-400 font-bold mb-1.5 tracking-wider">Password</label>
                <input
                        type="password"
                        id="password"
                        bind:value={password}
                        required
                        disabled={isLoading}
                        class="w-full bg-[#0f1924] border border-white/10 rounded-lg p-3 text-white placeholder-gray-500 outline-none focus:border-indigo-500 focus:ring-1 focus:ring-indigo-500 transition-all text-sm disabled:opacity-50"
                        placeholder="Enter password"
                />
            </div>

            <button
                    type="submit"
                    disabled={isLoading}
                    class="w-full flex justify-center py-3 px-4 border border-transparent rounded-lg shadow-lg shadow-indigo-500/20 text-sm font-medium text-white bg-indigo-600 hover:bg-indigo-500 focus:outline-none focus:ring-2 focus:ring-indigo-500 disabled:opacity-50 transition-all mt-8"
            >
                {isLoading && !activeSsoProviderId ? 'Signing in...' : 'Sign In'}
            </button>
        </form>

        {#if auth.ssoProviders.length > 0}
            <div class="mt-6 pt-6 border-t border-white/10 space-y-3">
                <p class="text-xs uppercase text-gray-400 font-bold text-center tracking-wider mb-3">
                    Or continue with SSO
                </p>

                {#each auth.ssoProviders as provider (provider.id)}
                    {@const hasValidBanner = provider.bannerMediaId && !failedBanners[provider.id]}

                    {#if hasValidBanner}
                        <div class="w-fit">
                            <button
                                    type="button"
                                    disabled={isLoading}
                                    onclick={() => handleSsoClick(provider.id)}
                                    class="group relative w-full overflow-hidden rounded-lg border border-white/10 hover:border-indigo-500/60 bg-[#0f1924] transition-all shadow-md hover:shadow-indigo-500/10 focus:outline-none focus:ring-2 focus:ring-indigo-500 disabled:opacity-50"
                                    title={`Log In via ${provider.name}`}
                            >
                                <div class="w-full h-full overflow-hidden">
                                    <img
                                            src={getSsoBannerUrl(provider.bannerMediaId!)}
                                            alt={`Log In via ${provider.name}`}
                                            class="object-cover group-hover:scale-[1.02] transition-transform duration-200"
                                    />
                                </div>
                            </button>
                        </div>
                    {:else}
                        <button
                                type="button"
                                disabled={isLoading}
                                onclick={() => handleSsoClick(provider.id)}
                                class="w-full flex items-center justify-center py-3 px-4 rounded-lg border border-white/10 hover:border-indigo-500/50 bg-[#0f1924] hover:bg-[#182638] text-sm font-medium text-gray-200 hover:text-white transition-all focus:outline-none focus:ring-2 focus:ring-indigo-500 disabled:opacity-50"
                        >
                            {activeSsoProviderId === provider.id ? `Redirecting to ${provider.name}...` : `Log In via ${provider.name}`}
                        </button>
                    {/if}
                {/each}
            </div>
        {/if}
    </div>
</div>