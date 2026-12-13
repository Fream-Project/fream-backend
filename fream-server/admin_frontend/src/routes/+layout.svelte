<script lang="ts">
    /**
     * Layout of the admin panel, login check, navigation and active tasks
     */
    import '../app.css';
    import {page} from '$app/state';
    import {onMount} from 'svelte';
    import {afterNavigate} from '$app/navigation';
    import {activeTasks, taskLinks, updateTasks} from '$lib/taskStore';
    import {createAuthManager} from '$lib/auth.svelte';
    import {can} from '$lib/permissions.svelte';
    import {findPage, loadPluginPages, refreshBadges} from '$lib/pluginPages.svelte';
    import AdminNav from '$lib/AdminNav.svelte';

    let { children } = $props();
    const auth = createAuthManager();

    // enable prerendering
    export const prerender = true;
    export const ssr = false;

    let isTasksExpanded = $state(false);

    // Side menu: always shown next to the page on wide windows, otherwise opened by the menu button
    let navOpen = $state(false);
    let wide = $state(false);

    onMount(() => {
        const media = window.matchMedia('(min-width: 1600px)');
        wide = media.matches;
        const onMedia = (e: MediaQueryListEvent) => { wide = e.matches; };
        media.addEventListener('change', onMedia);

        auth.checkAuth(page.url.pathname);
        updateTasks();

        const authInterval = setInterval(() => auth.checkAuth(page.url.pathname), 30000);
        const taskInterval = setInterval(updateTasks, 5000);
        const badgeInterval = setInterval(() => { if (auth.isAuthenticated) void refreshBadges(); }, 30000);

        return () => {
            media.removeEventListener('change', onMedia);
            clearInterval(authInterval);
            clearInterval(taskInterval);
            clearInterval(badgeInterval);
        };
    });

    afterNavigate(() => {
        auth.checkAuth(page.url.pathname);
    });

    // Pages of plugins: loaded after the login, again on every page change, plugins may have been switched
    let pagesLoadedFor = $state('');
    $effect(() => {
        if (!auth.isAuthenticated) return;
        const key = page.url.pathname;
        if (pagesLoadedFor === key) return;
        pagesLoadedFor = key;
        void loadPluginPages();
    });

    /**
     * Handles clicks outside the task menu to close it
     * @param event: MouseEvent
     */
    function handleClickOutside(event: MouseEvent) {
        const target = event.target as HTMLElement;
        if (!target.closest('.task-menu-container')) {
            isTasksExpanded = false;
        }
    }

    /**
     * Returns the title based on the current page path
     */
    function getTitle() {
        switch (page.url.pathname) {
            case "/":
                return "Games";
            case "/login":
                return "Login";
            case "/users":
                return "Users";
            case "/executors":
                return "Game Executors";
            case "/runtimes":
                return "Runtimes & Emulators";
            case "/libraries":
                return "Libraries";
            case "/settings":
                return "Settings";
            case "/plugins":
                return "Plugins";
            case "/roles":
                return "Roles & Rights";
            case "/platforms":
                return "Platforms";
        }
        if (page.url.pathname.startsWith('/plugin/')) {
            const p = findPage(page.params.plugin ?? '', page.params.page ?? '');
            if (p) return p.title;
        }
        return page.url.pathname;
    }
</script>

<svelte:head>
    <title>FREAM ADMIN PANEL - {getTitle()}</title>
</svelte:head>

<svelte:window onclick={handleClickOutside} />

{#if auth.isChecking && !auth.hasCheckedOnce}
    <div class="flex items-center justify-center min-h-screen bg-[#1b2838]">
        <div class="animate-spin rounded-full h-10 w-10 border-t-2 border-b-2 border-indigo-500"></div>
    </div>
{:else}
    {#if page.url.pathname !== '/login'}
        <header class="sticky top-0 z-50 w-full bg-[#131f2d] border-b border-white/10 shadow-sm">
            <div class="px-4 sm:px-6">
                <div class="flex items-center justify-between h-16">

                    <div class="flex items-center gap-4 min-w-0">
                        {#if !wide}
                            <button onclick={() => (navOpen = !navOpen)} aria-label="Menu" aria-expanded={navOpen}
                                    class="p-2 -ml-2 rounded-md text-gray-300 hover:text-white hover:bg-white/10 transition-colors">
                                <svg viewBox="0 0 24 24" class="w-6 h-6" fill="none" stroke="currentColor" stroke-width="1.8" aria-hidden="true">
                                    {#if navOpen}
                                        <path stroke-linecap="round" d="M6 6l12 12M18 6L6 18"/>
                                    {:else}
                                        <path stroke-linecap="round" d="M4 7h16M4 12h16M4 17h16"/>
                                    {/if}
                                </svg>
                            </button>
                        {/if}
                        <span class="font-bold text-xl text-white tracking-widest whitespace-nowrap">FREAM ADMIN PANEL</span>
                        <span class="hidden sm:block text-gray-500 truncate">{getTitle()}</span>
                    </div>

                    <div class="flex flex-row items-center">
                        <div class="relative task-menu-container mr-2.5">
                            <button
                                    onclick={() => isTasksExpanded = !isTasksExpanded}
                                    class="relative text-gray-400 hover:text-white transition-all duration-200 p-1 rounded-md hover:bg-white/5"
                            >
                                <svg xmlns="http://www.w3.org/2000/svg" fill="none" viewBox="0 0 24 24" stroke-width="1.5" stroke="currentColor" class="w-6 h-6 {isTasksExpanded ? 'text-indigo-400' : ''}">
                                    <path stroke-linecap="round" stroke-linejoin="round" d="M3.75 12h16.5m-16.5 3.75h16.5M3.75 19.5h16.5M5.625 4.5h12.75a1.875 1.875 0 010 3.75H5.625a1.875 1.875 0 010-3.75z" />
                                </svg>

                                {#if Object.keys($activeTasks).length > 0}
                                    <span class="absolute top-0 right-0 w-2.5 h-2.5 bg-indigo-500 rounded-full animate-pulse border-2 border-[#131f2d]"></span>
                                {/if}
                            </button>

                            {#if isTasksExpanded}
                                <div class="absolute right-0 mt-3 w-100 bg-[#131f2d] border border-indigo-500/20 rounded-xl shadow-2xl p-5 z-100 animate-in fade-in zoom-in duration-200 m-1">
                                    <h3 class="text-xs font-bold text-gray-500 uppercase mb-4 tracking-wider border-b border-white/5 pb-2">Active Tasks</h3>

                                    {#if Object.keys($activeTasks).length === 0}
                                        <p class="text-xs text-gray-600 italic">No tasks running.</p>
                                    {:else}
                                        <div class="space-y-4">
                                            {#snippet taskBody(name: string, message: string)}
                                                <div class="flex items-center gap-2">
                                                        <div class="relative w-2 h-2">
                                                            <div class="absolute w-2 h-2 bg-emerald-500 rounded-full animate-ping"></div>
                                                            <div class="absolute w-2 h-2 bg-emerald-400 rounded-full"></div>
                                                        </div>
                                                        <span class="text-xs text-gray-400 font-mono font-bold uppercase tracking-wider">{name}</span>
                                                    </div>
                                                    <p class="text-xs text-white font-mono truncate" title={message}>{message}</p>
                                            {/snippet}
                                            {#each Object.entries($activeTasks) as [name, message]}
                                                {#if $taskLinks[name]}
                                                    <a href={$taskLinks[name]} onclick={() => isTasksExpanded = false}
                                                       class="block p-2.5 bg-[#0f1924] rounded-lg border border-white/5 space-y-1.5 hover:border-indigo-500/40 hover:bg-[#13202e] transition-colors">
                                                        {@render taskBody(name, message)}
                                                    </a>
                                                {:else}
                                                    <div class="p-2.5 bg-[#0f1924] rounded-lg border border-white/5 space-y-1.5">
                                                        {@render taskBody(name, message)}
                                                    </div>
                                                {/if}
                                            {/each}
                                        </div>
                                    {/if}
                                </div>
                            {/if}
                        </div>

                        <button onclick={() => auth.logout()}
                                class="text-sm font-medium text-gray-400 hover:text-red-400 transition-colors ml-2">
                            Logout
                        </button>
                    </div>

                </div>
            </div>
        </header>
    {/if}

    <div class="flex">
        {#if page.url.pathname !== '/login'}
            <AdminNav bind:open={navOpen} {wide} />
        {/if}
        <main class="flex-1 min-w-0">
            <div class="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 py-8">
                {@render children()}
            </div>
        </main>
    </div>
{/if}