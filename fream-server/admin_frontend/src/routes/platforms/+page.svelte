<script lang="ts">
    /**
     * Platforms games run on natively, e.g. Windows, Linux or a console
     * Games, libraries as scan default and executors refer to them, a used platform cannot be deleted
     */
    import { onMount } from 'svelte';
    import {
        platforms, loadPlatforms, fetchUsage, createPlatform, renamePlatform, deletePlatform, usageText,
        type PlatformUsage
    } from '$lib/platforms.svelte';

    let usage = $state<Record<string, PlatformUsage>>({});
    let newName = $state('');
    let editing = $state<string | null>(null);
    let editName = $state('');
    let message = $state('');
    let messageKind = $state<'ok' | 'error'>('ok');
    let busy = $state(false);

    /**
     * Loads platforms and their usage
     */
    async function refresh() {
        await loadPlatforms();
        usage = await fetchUsage();
    }

    /**
     * Shows a message
     * @param text: string message
     * @param kind: 'ok' | 'error' ok or error
     */
    function say(text: string, kind: 'ok' | 'error') {
        message = text;
        messageKind = kind;
    }

    /**
     * Creates the platform of the form
     * @param e: Event form submit
     */
    async function add(e: Event) {
        e.preventDefault();
        if (!newName.trim()) return;
        busy = true;
        const res = await createPlatform(newName);
        busy = false;
        if (res.ok) {
            say(`${newName.trim()} added.`, 'ok');
            newName = '';
            usage = await fetchUsage();
        } else {
            say(res.error ?? 'Adding failed.', 'error');
        }
    }

    /**
     * Opens the rename field
     * @param id: string platform id
     * @param name: string current name
     */
    function startEdit(id: string, name: string) {
        editing = id;
        editName = name;
    }

    /**
     * Saves the new name
     * @param id: string platform id
     */
    async function saveEdit(id: string) {
        busy = true;
        const res = await renamePlatform(id, editName);
        busy = false;
        if (res.ok) {
            editing = null;
            say('Renamed.', 'ok');
        } else {
            say(res.error ?? 'Renaming failed.', 'error');
        }
    }

    /**
     * Deletes a platform after confirmation
     * @param id: string platform id
     * @param name: string name for the question
     */
    async function remove(id: string, name: string) {
        if (!confirm(`Delete the platform "${name}"?`)) return;
        busy = true;
        const res = await deletePlatform(id);
        busy = false;
        if (res.ok) {
            say(`${name} deleted.`, 'ok');
            usage = await fetchUsage();
        } else if (res.usage) {
            say(`${name} is still used by ${usageText(res.usage)}. Change those first.`, 'error');
        } else {
            say(res.error ?? 'Deleting failed.', 'error');
        }
    }

    onMount(refresh);
</script>

<div class="space-y-6">
    <div>
        <h1 class="text-3xl font-bold text-white tracking-tight">Platforms</h1>
        <p class="text-gray-400 mt-1 max-w-3xl">
            The platform a game runs on natively, for example Windows or a console. A library can give it to the games
            its scan finds, executors can name the platforms they suit. A platform in use cannot be deleted.
        </p>
    </div>

    <form onsubmit={add} class="flex gap-3 max-w-xl">
        <input bind:value={newName} maxlength="60" placeholder="New platform"
               class="flex-1 p-2.5 bg-[#131f2d] border border-white/10 rounded-lg text-white outline-none focus:border-indigo-500 text-sm"/>
        <button type="submit" disabled={busy || !newName.trim()}
                class="bg-emerald-600 hover:bg-emerald-500 disabled:opacity-50 text-white px-4 py-2 rounded-lg text-sm font-medium transition-colors">
            Add
        </button>
    </form>

    {#if message}
        <p class="text-sm {messageKind === 'ok' ? 'text-emerald-400' : 'text-red-400'}">{message}</p>
    {/if}

    <div class="overflow-x-auto bg-[#131f2d] rounded-lg border border-white/10 shadow-sm">
        <table class="w-full text-left border-collapse">
            <thead class="bg-[#1c2a38] text-gray-300 uppercase text-xs font-semibold">
            <tr>
                <th class="px-6 py-4">Name</th>
                <th class="px-6 py-4">Used by</th>
                <th class="px-6 py-4 text-right">Actions</th>
            </tr>
            </thead>
            <tbody class="divide-y divide-white/10 text-white">
            {#if !platforms.loaded}
                <tr><td colspan="3" class="px-6 py-8 text-center text-gray-400">Loading platforms...</td></tr>
            {:else if platforms.list.length === 0}
                <tr><td colspan="3" class="px-6 py-8 text-center text-gray-400">No platforms yet.</td></tr>
            {:else}
                {#each platforms.list as p (p.id)}
                    {@const u = usage[p.id]}
                    <tr class="hover:bg-white/5 transition-colors">
                        <td class="px-6 py-3 font-medium">
                            {#if editing === p.id}
                                <input bind:value={editName} maxlength="60"
                                       onkeydown={(e) => { if (e.key === 'Enter') saveEdit(p.id); if (e.key === 'Escape') editing = null; }}
                                       class="p-2 bg-[#0f1924] border border-white/10 rounded-lg text-white outline-none focus:border-indigo-500 text-sm w-72"/>
                            {:else}
                                {p.name}
                            {/if}
                        </td>
                        <td class="px-6 py-3 text-sm text-gray-400">{u && (u.games || u.libraries || u.executors) ? usageText(u) : 'Unused'}</td>
                        <td class="px-6 py-3 text-right space-x-4 whitespace-nowrap">
                            {#if editing === p.id}
                                <button onclick={() => saveEdit(p.id)} disabled={busy} class="text-emerald-400 hover:text-emerald-300 text-sm font-medium">Save</button>
                                <button onclick={() => (editing = null)} class="text-gray-400 hover:text-white text-sm font-medium">Cancel</button>
                            {:else}
                                <button onclick={() => startEdit(p.id, p.name)} class="text-indigo-400 hover:text-indigo-300 text-sm font-medium">Rename</button>
                                <button onclick={() => remove(p.id, p.name)} disabled={busy} class="text-red-400 hover:text-red-300 text-sm font-medium">Delete</button>
                            {/if}
                        </td>
                    </tr>
                {/each}
            {/if}
            </tbody>
        </table>
    </div>
</div>
