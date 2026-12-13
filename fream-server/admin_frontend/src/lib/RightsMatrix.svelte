<script lang="ts">
    /**
     * Rights and limits of a role or of personal adjustments of a user
     * Per right not set, Allow or Deny, per limit a number, empty not set, -1 unlimited
     * Rights the viewer lacks cannot be changed, the server refuses it anyway
     */
    import {can} from '$lib/permissions.svelte';
    import {type Grant, groupName, type LimitDef, type PermissionDef} from '$lib/roles.svelte';

    let {
        permissions,
        limits,
        grants = $bindable(),
        limitValues = $bindable(),
        readonly = false,
        followsDefaults = false,
        effective = null
    }: {
        permissions: PermissionDef[];
        limits: LimitDef[];
        grants: Record<string, Grant>;
        limitValues: Record<string, number>;
        readonly?: boolean;
        followsDefaults?: boolean;
        effective?: Record<string, { allowed: boolean; decidedBy: string }> | null;
    } = $props();

    let filter = $state('');

    const groups = $derived.by(() => {
        const q = filter.trim().toLowerCase();
        const map = new Map<string, PermissionDef[]>();
        for (const p of permissions) {
            if (q && !p.name.toLowerCase().includes(q) && !p.key.includes(q)) continue;
            const g = groupName(p.group);
            if (!map.has(g)) map.set(g, []);
            map.get(g)!.push(p);
        }
        return [...map.entries()];
    });

    /**
     * Sets a grant, null removes it
     * @param key: string right
     * @param value: Grant | null ALLOW, DENY or null
     */
    function set(key: string, value: Grant | null) {
        const next = { ...grants };
        if (value === null) delete next[key];
        else next[key] = value;
        grants = next;
    }

    /**
     * Sets a limit from the input, empty removes it
     * @param key: string limit
     * @param raw: string input text
     */
    function setLimit(key: string, raw: string) {
        const next = { ...limitValues };
        const trimmed = raw.trim();
        if (trimmed === '') delete next[key];
        else {
            const n = Number(trimmed);
            if (Number.isInteger(n)) next[key] = n;
        }
        limitValues = next;
    }

    const button = 'px-2 py-0.5 text-xs rounded border transition-colors disabled:opacity-40 disabled:cursor-not-allowed';
</script>

<div class="space-y-4">
    <input type="text" bind:value={filter} placeholder="Filter rights..."
           class="w-full md:w-72 bg-[#131f2d] border border-white/10 rounded-lg px-3 py-2 text-white text-sm focus:outline-none focus:ring-2 focus:ring-indigo-500/50" />

    {#each groups as [name, items] (name)}
        <div class="rounded-lg border border-white/10 overflow-hidden">
            <div class="px-4 py-2 bg-[#1c2a38] text-xs uppercase tracking-wider font-bold text-gray-400">{name}</div>
            <div class="divide-y divide-white/5">
                {#each items as p (p.key)}
                    {@const value = grants[p.key] ?? null}
                    {@const locked = readonly || !can(p.key)}
                    <div class="px-4 py-2 flex flex-col sm:flex-row sm:items-center justify-between gap-2">
                        <div class="min-w-0">
                            <div class="text-sm text-white">{p.name}</div>
                            <div class="text-xs text-gray-500">{p.description} <span class="font-mono">{p.key}</span></div>
                            {#if effective && effective[p.key]}
                                <div class="text-xs mt-0.5 {effective[p.key].allowed ? 'text-emerald-400' : 'text-red-300'}">
                                    Effective: {effective[p.key].allowed ? 'allowed' : 'denied'} ({effective[p.key].decidedBy})
                                </div>
                            {:else if value === null && followsDefaults && p.grantedByDefault}
                                <div class="text-xs mt-0.5 text-emerald-400/70">Allowed by default</div>
                            {/if}
                        </div>
                        <div class="flex gap-1 shrink-0" title={locked && !readonly ? 'You do not have this right yourself' : ''}>
                            <button disabled={locked} onclick={() => set(p.key, null)}
                                    class="{button} {value === null ? 'bg-white/15 border-white/30 text-white' : 'border-white/10 text-gray-400 hover:bg-white/10'}">Not set</button>
                            <button disabled={locked} onclick={() => set(p.key, 'ALLOW')}
                                    class="{button} {value === 'ALLOW' ? 'bg-emerald-600 border-emerald-500 text-white' : 'border-white/10 text-gray-400 hover:bg-white/10'}">Allow</button>
                            <button disabled={locked} onclick={() => set(p.key, 'DENY')}
                                    class="{button} {value === 'DENY' ? 'bg-red-600 border-red-500 text-white' : 'border-white/10 text-gray-400 hover:bg-white/10'}">Deny</button>
                        </div>
                    </div>
                {/each}
            </div>
        </div>
    {/each}

    {#if limits.length > 0}
        <div class="rounded-lg border border-white/10 overflow-hidden">
            <div class="px-4 py-2 bg-[#1c2a38] text-xs uppercase tracking-wider font-bold text-gray-400">Limits (empty = not set, -1 = unlimited)</div>
            <div class="divide-y divide-white/5">
                {#each limits as l (l.key)}
                    <div class="px-4 py-2 flex flex-col sm:flex-row sm:items-center justify-between gap-2">
                        <div class="min-w-0">
                            <div class="text-sm text-white">{l.name}</div>
                            <div class="text-xs text-gray-500">{l.description} (default {l.defaultValue}{l.unit ? ' ' + l.unit : ''}) <span class="font-mono">{l.key}</span></div>
                        </div>
                        <div class="flex items-center gap-2 shrink-0">
                            <input type="number" min="-1" step="1" disabled={readonly}
                                   value={limitValues[l.key] ?? ''}
                                   onchange={(e) => setLimit(l.key, (e.currentTarget as HTMLInputElement).value)}
                                   class="w-28 bg-[#131f2d] border border-white/10 rounded-lg px-3 py-1.5 text-white text-sm disabled:opacity-50" />
                            <span class="text-xs text-gray-400 w-8">{l.unit}</span>
                        </div>
                    </div>
                {/each}
            </div>
        </div>
    {/if}
</div>
