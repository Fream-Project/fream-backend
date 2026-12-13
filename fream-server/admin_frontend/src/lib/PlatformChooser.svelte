<script lang="ts">
    /**
     * Several platforms to tick, e.g. the game platforms an executor suits
     */
    import { platforms } from '$lib/platforms.svelte';

    let { selected = $bindable([]), hint = '' }: { selected: string[]; hint?: string } = $props();

    /**
     * Adds or removes a platform
     * @param id: string platform id
     * @param on: boolean checked
     */
    function toggle(id: string, on: boolean) {
        selected = on ? [...selected, id] : selected.filter((x) => x !== id);
    }
</script>

{#if platforms.list.length === 0}
    <p class="text-xs text-gray-500">No platforms yet. Create them under Platforms.</p>
{:else}
    <div class="flex flex-wrap gap-2">
        {#each platforms.list as p (p.id)}
            {@const on = selected.includes(p.id)}
            <label class="flex items-center gap-2 px-3 py-1.5 rounded-lg border text-sm cursor-pointer transition-colors
                          {on ? 'bg-indigo-600/20 border-indigo-500/50 text-white' : 'bg-[#131f2d] border-white/10 text-gray-300 hover:border-white/20'}">
                <input type="checkbox" checked={on} onchange={(e) => toggle(p.id, e.currentTarget.checked)} class="accent-indigo-500"/>
                {p.name}
            </label>
        {/each}
    </div>
{/if}
{#if hint}<p class="text-xs text-gray-500 mt-1.5">{hint}</p>{/if}
