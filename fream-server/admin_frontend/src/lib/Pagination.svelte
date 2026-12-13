<script lang="ts">
    /**
     * Page navigation under a table, previous, page numbers, next and entries per page
     * Size 0 shows all, `page` starts at 1
     */
    let {
        total,
        page,
        pageSize,
        sizes = [10, 20, 50, 100, 200, 0],
        onPage,
        onPageSize
    }: {
        total: number;
        page: number;
        pageSize: number;
        sizes?: number[];
        onPage: (page: number) => void;
        onPageSize: (size: number) => void;
    } = $props();

    const pageCount = $derived(pageSize > 0 ? Math.max(1, Math.ceil(total / pageSize)) : 1);
    const first = $derived(total === 0 ? 0 : pageSize > 0 ? (page - 1) * pageSize + 1 : 1);
    const last = $derived(pageSize > 0 ? Math.min(total, page * pageSize) : total);

    /**
     * First, last and two pages around the current one, gaps as null
     */
    const pages = $derived.by(() => {
        const wanted = new Set([1, pageCount, page - 2, page - 1, page, page + 1, page + 2]);
        const sorted = [...wanted].filter(p => p >= 1 && p <= pageCount).sort((a, b) => a - b);
        const out: (number | null)[] = [];
        sorted.forEach((p, i) => {
            if (i > 0 && p - sorted[i - 1] > 1) out.push(null);
            out.push(p);
        });
        return out;
    });

    const btn = 'min-w-8 h-8 px-2 inline-flex items-center justify-center rounded border text-sm transition-colors';
    const idle = 'bg-white/5 border-white/10 text-gray-300 hover:bg-indigo-500/20 hover:border-indigo-500/40';
</script>

{#if total > 0}
    <nav class="flex flex-wrap items-center justify-between gap-3 px-4 py-3 border-t border-white/10 text-sm text-gray-400" aria-label="Pages">
        <span>{first}–{last} of {total}</span>

        {#if pageCount > 1}
            <div class="flex items-center gap-1">
                <button type="button" class="{btn} {idle} disabled:opacity-30 disabled:cursor-default" disabled={page <= 1} onclick={() => onPage(page - 1)} title="Previous page" aria-label="Previous page">
                    <svg viewBox="0 0 16 16" class="w-3 h-3" aria-hidden="true"><path d="M10 3L5 8l5 5" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/></svg>
                </button>
                {#each pages as p, i (p ?? `gap-${i}`)}
                    {#if p === null}
                        <span class="px-1" aria-hidden="true">...</span>
                    {:else}
                        <button
                                type="button"
                                class="{btn} {p === page ? 'bg-indigo-600 border-indigo-600 text-white font-semibold' : idle}"
                                aria-current={p === page ? 'page' : undefined}
                                onclick={() => onPage(p)}
                        >{p}</button>
                    {/if}
                {/each}
                <button type="button" class="{btn} {idle} disabled:opacity-30 disabled:cursor-default" disabled={page >= pageCount} onclick={() => onPage(page + 1)} title="Next page" aria-label="Next page">
                    <svg viewBox="0 0 16 16" class="w-3 h-3" aria-hidden="true"><path d="M6 3l5 5-5 5" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/></svg>
                </button>
            </div>
        {/if}

        <label class="flex items-center gap-2">
            <span>Per page</span>
            <select
                    class="p-1.5 bg-[#0f1923] border border-white/10 rounded text-white outline-none focus:border-indigo-500"
                    onchange={(e) => onPageSize(Number((e.currentTarget as HTMLSelectElement).value))}
            >
                {#each sizes as size}
                    <option value={size} selected={size === pageSize}>{size === 0 ? 'All' : size}</option>
                {/each}
            </select>
        </label>
    </nav>
{/if}
