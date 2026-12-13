<script lang="ts">
    /**
     * Side menu of the admin panel, pages in groups, plugin pages with their counters
     * From 1600 px always next to the content, below it opens over the page from the menu button
     */
    import { page } from '$app/state';
    import { can } from '$lib/permissions.svelte';
    import { pageId, pluginPages } from '$lib/pluginPages.svelte';

    let { open = $bindable(false), wide = false }: { open: boolean; wide: boolean } = $props();

    type Item = { href: string; label: string; visible: () => boolean; count?: number };

    const groups: { title: string; items: Item[] }[] = $derived([
        {
            title: 'Games',
            items: [
                { href: '/', label: 'Games', visible: () => can('admin.games.manage') },
                { href: '/libraries', label: 'Libraries', visible: () => can('admin.libraries.manage') },
                { href: '/platforms', label: 'Platforms', visible: () => can('admin.games.manage') },
                { href: '/executors', label: 'Game Executors', visible: () => can('admin.executors.manage') },
                { href: '/runtimes', label: 'Runtimes', visible: () => can('admin.runtimes.manage') }
            ]
        },
        {
            title: 'Users',
            items: [
                { href: '/users', label: 'Users', visible: () => can('admin.users.view') },
                { href: '/roles', label: 'Roles', visible: () => can('admin.users.view') || can('admin.roles.manage') }
            ]
        },
        {
            title: 'System',
            items: [
                { href: '/plugins', label: 'Plugins', visible: () => can('admin.plugins.manage') },
                { href: '/settings', label: 'Settings', visible: () => can('admin.settings.manage') || can('admin.sso.manage') }
            ]
        },
        {
            title: 'Plugin pages',
            items: pluginPages.pages.map((p) => ({
                href: `/plugin/${p.pluginId}/${p.key}`,
                label: p.title,
                visible: () => true,
                count: pluginPages.counts[pageId(p)] ?? 0
            }))
        }
    ]);

    const docked = $derived(wide);

    /**
     * Link belongs to the open page
     * @param href: string link target
     * @return boolean true if active
     */
    function isActive(href: string) {
        return page.url.pathname === href;
    }

    /**
     * Closes the mobile menu
     */
    function close() {
        if (!docked) open = false;
    }
</script>

<svelte:window onkeydown={(e) => { if (e.key === 'Escape' && open && !docked) open = false; }} />

{#if open && !docked}
    <button class="fixed inset-0 top-16 z-40 bg-black/50 backdrop-blur-[1px] cursor-default" aria-label="Close menu"
            onclick={() => (open = false)}></button>
{/if}

{#if open || docked}
    <aside class="{docked ? 'sticky top-16 shrink-0' : 'fixed left-0 top-16 z-50 shadow-2xl'} h-[calc(100vh-4rem)] w-64 bg-[#131f2d] border-r border-white/10 flex flex-col"
           aria-label="Navigation">
        <nav class="flex-1 overflow-y-auto py-4">
            {#each groups as group (group.title)}
                {@const items = group.items.filter((i) => i.visible())}
                {#if items.length > 0}
                    <div class="px-3 mb-4">
                        <h2 class="px-3 mb-1 text-[11px] font-bold uppercase tracking-wider text-gray-500">{group.title}</h2>
                        {#each items as item (item.href)}
                            <a href={item.href} onclick={close}
                               class="flex items-center justify-between gap-2 px-3 py-2 rounded-md text-sm font-medium transition-colors {isActive(item.href) ? 'bg-indigo-600 text-white' : 'text-gray-300 hover:bg-white/10 hover:text-white'}">
                                <span class="truncate">{item.label}</span>
                                {#if (item.count ?? 0) > 0}
                                    <span class="min-w-5 h-5 px-1.5 rounded-full bg-indigo-500 text-white text-[11px] font-bold leading-5 text-center">{item.count}</span>
                                {/if}
                            </a>
                        {/each}
                    </div>
                {/if}
            {/each}
        </nav>
    </aside>
{/if}
