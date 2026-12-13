<script lang="ts">
    import {emptySaveEntry, KEY_PATTERN, previewPath, SAVE_PATH_BUILTINS, type SaveEntry} from '$lib/saveEntries';

    /**
     * Edits a list of save entries
     * `allowGlobal` allows the GLOBAL binding, only for execution plans
     * `variables` are path variables usable in the paths, their origin is shown in the placeholder list
     */
    let {
        entries = $bindable(),
        allowGlobal,
        variables = {},
        variablesOrigin = 'this plan'
    }: {
        entries: SaveEntry[];
        allowGlobal: boolean;
        variables?: Record<string, string>;
        variablesOrigin?: string;
    } = $props();

    /**
     * Adds an empty entry
     */
    function add() {
        entries = [...entries, emptySaveEntry()];
    }

    /**
     * Removes an entry
     * @param index: number row
     */
    function remove(index: number) {
        entries = entries.filter((_, i) => i !== index);
    }

    /**
     * Problems of an entry
     * @param entry: SaveEntry entry
     * @param index: number row
     * @return string[] messages
     */
    function problems(entry: SaveEntry, index: number): string[] {
        const list: string[] = [];
        if (!KEY_PATTERN.test(entry.name)) list.push('Name: lower case letters, digits, "-", "_"');
        if (entries.some((e, i) => i !== index && e.name === entry.name)) list.push('Name used twice');
        if (!/^\{[A-Z][A-Z0-9_]*\}/.test(entry.path)) list.push('Path must start with a placeholder');
        if (entry.path.split(/[\\/]/).includes('..')) list.push('Path must not contain ".."');
        if (entry.binding === 'GLOBAL' && !entry.shareKey) list.push('GLOBAL needs a share key');
        if (entry.shareKey && !KEY_PATTERN.test(entry.shareKey)) list.push('Share key: lower case letters, digits, "-", "_"');
        return list;
    }
</script>

<div class="space-y-3">
    <div class="bg-[#131f2d] border border-white/5 rounded-lg p-3 text-[11px] text-gray-400 space-y-1">
        <div class="text-gray-300 font-bold">Placeholders for save paths</div>
        {#each SAVE_PATH_BUILTINS as builtin}
            <div><span class="font-mono text-indigo-300">{'{' + builtin.name + '}'}</span> <span class="text-gray-500">built-in</span> - {builtin.description}</div>
        {/each}
        {#each Object.keys(variables).filter(Boolean) as name}
            <div><span class="font-mono text-emerald-300">{'{' + name + '}'}</span> <span class="text-gray-500">from {variablesOrigin}</span> - {variables[name]}</div>
        {/each}
        <div class="text-gray-500 pt-1">
            Binding: GAME = shared by all executors of the game; GROUP = shared by all executors of the game with the same
            share key (empty: the executor's ID); GLOBAL = shared by all games with the share key (plans only).
            Per device = every device keeps its own archive (e.g. emulator settings with device bound controller IDs).
        </div>
    </div>

    {#if entries.length === 0}
        <p class="text-xs text-gray-500 italic py-1">No save entries.</p>
    {/if}

    {#each entries as entry, index}
        {@const issues = problems(entry, index)}
        <div class="bg-[#131f2d] border border-white/10 rounded-lg p-3 space-y-2">
            <div class="grid grid-cols-1 md:grid-cols-12 gap-2">
                <input type="text" bind:value={entry.name} placeholder="saves" aria-label="Entry name"
                       class="md:col-span-2 bg-[#0f1924] border border-white/10 rounded px-2 py-1.5 text-white text-xs font-mono focus:outline-none focus:ring-1 focus:ring-indigo-500"/>
                <input type="text" bind:value={entry.path} placeholder={'{GAME_DIR}/saves'} aria-label="Path"
                       class="md:col-span-4 bg-[#0f1924] border border-white/10 rounded px-2 py-1.5 text-white text-xs font-mono focus:outline-none focus:ring-1 focus:ring-indigo-500"/>
                <select bind:value={entry.kind} aria-label="Kind"
                        class="md:col-span-2 bg-[#0f1924] border border-white/10 rounded px-1 py-1.5 text-white text-xs">
                    <option value="DIRECTORY">Folder</option>
                    <option value="FILE">File</option>
                </select>
                <select bind:value={entry.binding} aria-label="Binding"
                        class="md:col-span-2 bg-[#0f1924] border border-white/10 rounded px-1 py-1.5 text-white text-xs">
                    <option value="GAME">GAME</option>
                    <option value="GROUP">GROUP</option>
                    {#if allowGlobal || entry.binding === 'GLOBAL'}<option value="GLOBAL">GLOBAL</option>{/if}
                </select>
                <button type="button" onclick={() => remove(index)}
                        class="md:col-span-2 text-red-400 hover:text-white hover:bg-red-600/60 rounded px-2 py-1 text-xs border border-red-500/30">
                    Remove
                </button>
            </div>
            <div class="flex flex-wrap items-center gap-4 text-xs text-gray-300">
                {#if entry.binding !== 'GAME'}
                    <label class="flex items-center gap-2">
                        Share key
                        <input type="text" value={entry.shareKey ?? ''} oninput={(e) => (entry.shareKey = e.currentTarget.value.trim() || null)}
                               placeholder={entry.binding === 'GROUP' ? 'executor ID' : 'emulator'}
                               class="bg-[#0f1924] border border-white/10 rounded px-2 py-1 text-white text-xs font-mono w-36"/>
                    </label>
                {/if}
                <label class="flex items-center gap-2 cursor-pointer">
                    <input type="checkbox" bind:checked={entry.perDevice} class="accent-indigo-500"/>
                    Per device
                </label>
            </div>
            <div class="text-[11px] text-gray-500 font-mono" title="Example on a player's machine">
                {#each previewPath(entry.path, variables).split('/') as segment, i}{#if i > 0}/<wbr />{/if}<span class="whitespace-nowrap">{segment}</span>{/each}
            </div>
            {#if issues.length > 0}
                <div class="text-[11px] text-amber-400">{issues.join(' · ')}</div>
            {/if}
        </div>
    {/each}

    <button type="button" onclick={add}
            class="bg-indigo-600/20 hover:bg-indigo-600 text-indigo-300 hover:text-white px-3 py-1.5 rounded-lg text-xs font-medium border border-indigo-500/30 transition-all">
        + Add Save Entry
    </button>
</div>
