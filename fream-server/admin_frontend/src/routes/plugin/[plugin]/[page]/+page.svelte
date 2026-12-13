<script lang="ts">
    /**
     * Page of a plugin with its own navigation entry, AdminPage
     * Page comes from the plugin jar, gets the admin login with postMessage like the config pages behind the gear icon
     */
    import {page} from '$app/state';
    import {findPage, pluginPages, refreshBadges} from '$lib/pluginPages.svelte';

    let frame = $state<HTMLIFrameElement | null>(null);

    const current = $derived(findPage(page.params.plugin ?? '', page.params.page ?? ''));
    /**
     * A route inside the plugin page, e.g. #/activity from an active task is handed on to it
     */
    const src = $derived(current ? current.url + (/^#\/[\w\-/%]*$/.test(page.url.hash) ? page.url.hash : '') : '');

    /**
     * Sends login and theme to the plugin page
     */
    function init() {
        if (!frame?.contentWindow || !current) return;
        frame.contentWindow.postMessage({
            type: 'fream:init',
            pluginId: current.pluginId,
            page: current.key,
            token: localStorage.getItem('token'),
            theme: 'dark'
        }, window.location.origin);
    }

    /**
     * The page reports a change of its counter, {"type": "fream:badge"}: ask again at once
     * @param e: MessageEvent
     */
    function onMessage(e: MessageEvent) {
        if (e.origin !== window.location.origin || e.source !== frame?.contentWindow) return;
        if (e.data?.type === 'fream:badge') void refreshBadges();
    }
</script>

<svelte:window onmessage={onMessage} />

{#if current}
    <iframe bind:this={frame} onload={init} {src} title={current.title}
            class="w-full h-[calc(100vh-8rem)] rounded-xl border border-white/10 bg-[#0f1924]"></iframe>
{:else if pluginPages.pages.length > 0}
    <div class="bg-[#131f2d] border border-white/10 rounded-xl p-6 text-gray-300">
        This page does not exist, its plugin is switched off, or you lack the right to open it.
    </div>
{/if}
