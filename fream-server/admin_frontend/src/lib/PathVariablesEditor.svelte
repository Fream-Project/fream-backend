<script lang="ts">
    import {previewPath, SAVE_PATH_BUILTINS, VARIABLE_PATTERN} from '$lib/saveEntries';

    /**
     * Path variables of an execution plan, name -> value with placeholders, e.g. USER_HOME =
     * {PREFIX_PATH}/pfx/drive_c/users/steamuser, usable in save paths and in the steps
     */
    let { variables = $bindable() }: { variables: { key: string; value: string }[] } = $props();

    const map = $derived(Object.fromEntries(variables.filter((v) => v.key.trim()).map((v) => [v.key.trim(), v.value])));

    /**
     * Problem of a variable row
     * @param name: string variable name
     * @param index: number row
     * @return string | null message, null if fine
     */
    function problem(name: string, index: number): string | null {
        const key = name.trim();
        if (!VARIABLE_PATTERN.test(key)) return 'Upper case letters, digits and "_"';
        if (SAVE_PATH_BUILTINS.some((b) => b.name === key)) return 'Built-in name';
        if (variables.some((v, i) => i !== index && v.key.trim() === key)) return 'Defined twice';
        return null;
    }
</script>

<div class="space-y-2">
    {#if variables.length === 0}
        <p class="text-xs text-gray-500 italic py-1">No path variables defined.</p>
    {/if}
    {#each variables as variable, index}
        {@const issue = problem(variable.key, index)}
        <div class="flex flex-col gap-1">
            <div class="flex items-center gap-3">
                <input type="text" bind:value={variable.key} placeholder="USER_HOME" aria-label="Variable name"
                       class="w-1/3 bg-[#131f2d] border border-white/10 rounded-lg px-3 py-2 text-white text-xs font-mono focus:outline-none focus:ring-2 focus:ring-indigo-500/50"/>
                <input type="text" bind:value={variable.value} placeholder={'{PREFIX_PATH}/pfx/drive_c/users/steamuser'} aria-label="Variable value"
                       class="flex-1 bg-[#131f2d] border border-white/10 rounded-lg px-3 py-2 text-white text-xs font-mono focus:outline-none focus:ring-2 focus:ring-indigo-500/50"/>
                <button type="button" onclick={() => (variables = variables.filter((_, i) => i !== index))}
                        class="text-red-400 hover:text-white hover:bg-red-600/60 rounded px-2 py-1.5 text-xs border border-red-500/30">
                    Remove
                </button>
            </div>
            <div class="text-[11px] font-mono pl-1 {issue ? 'text-amber-400' : 'text-gray-500'}">
                {issue ?? previewPath(variable.value, map)}
            </div>
        </div>
    {/each}
    <button type="button" onclick={() => (variables = [...variables, { key: '', value: '' }])}
            class="bg-indigo-600/20 hover:bg-indigo-600 text-indigo-300 hover:text-white px-3 py-1.5 rounded-lg text-xs font-medium border border-indigo-500/30 transition-all">
        + Add Path Variable
    </button>
</div>
