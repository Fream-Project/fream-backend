<script lang="ts">
    /**
     * Roles with rights, limits and content rights, game tags for content rights
     */
    import {onMount} from 'svelte';
    import RightsMatrix from '$lib/RightsMatrix.svelte';
    import {apiErrorMessage, can} from '$lib/permissions.svelte';
    import {
        createRole,
        createTag,
        deleteRole,
        deleteTag,
        fetchDefinitions,
        fetchRoles,
        fetchTags,
        type Grant,
        type LimitDef,
        moveRole,
        type PermissionDef,
        type Role,
        type Tag,
        updateRole,
        updateTag
    } from '$lib/roles.svelte';

    let roles = $state<Role[]>([]);
    let permissions = $state<PermissionDef[]>([]);
    let limits = $state<LimitDef[]>([]);
    let tags = $state<Tag[]>([]);
    let error = $state<string | null>(null);
    let busy = $state(false);

    // Editor
    let selected = $state<Role | null>(null);
    let isNew = $state(false);
    let name = $state('');
    let description = $state('');
    let followsDefaults = $state(false);
    let assignToNewUsers = $state(false);
    let grants = $state<Record<string, Grant>>({});
    let limitValues = $state<Record<string, number>>({});

    // Tags
    let newTagName = $state('');
    let newTagDescription = $state('');

    /**
     * Loads roles, rights and limits
     */
    async function load() {
        try {
            const [r, d, t] = await Promise.all([fetchRoles(), fetchDefinitions(), fetchTags()]);
            roles = r;
            permissions = d.permissions;
            limits = d.limits;
            tags = t;
            if (selected) {
                const again = r.find((x) => x.id === selected!.id);
                if (again) select(again);
            }
        } catch (e) {
            error = apiErrorMessage(e);
        }
    }

    /**
     * Opens a role in the form
     * @param role: Role role
     */
    function select(role: Role) {
        selected = role;
        isNew = false;
        name = role.name;
        description = role.description;
        followsDefaults = role.followsDefaults;
        assignToNewUsers = role.assignToNewUsers;
        grants = { ...role.grants };
        limitValues = { ...role.limits };
    }

    /**
     * Opens an empty form for a new role
     */
    function startNew() {
        selected = null;
        isNew = true;
        name = '';
        description = '';
        followsDefaults = false;
        assignToNewUsers = false;
        grants = {};
        limitValues = {};
    }

    /**
     * Runs an action with busy state and error
     * @param action: () => Promise<unknown> API call
     */
    async function run(action: () => Promise<unknown>) {
        busy = true;
        error = null;
        try {
            await action();
            await load();
        } catch (e) {
            error = apiErrorMessage(e);
        }
        busy = false;
    }

    /**
     * Creates or saves the role of the form
     */
    async function save() {
        const form = { name, description, followsDefaults, assignToNewUsers, grants, limits: limitValues };
        await run(async () => {
            const saved = isNew ? await createRole(form) : await updateRole(selected!.id, form);
            selected = saved;
            isNew = false;
        });
    }

    /**
     * Deletes the open role after confirmation
     */
    async function remove() {
        if (!selected || !confirm(`Delete the role "${selected.name}"? Its users lose it.`)) return;
        await run(async () => {
            await deleteRole(selected!.id);
            selected = null;
        });
    }

    const editing = $derived(isNew || (selected !== null && selected.editable));
    const contentPermissions = $derived(permissions);

    onMount(load);
</script>

<div class="mb-8 flex flex-col sm:flex-row sm:items-center justify-between gap-4">
    <div>
        <h1 class="text-2xl font-bold text-white">Roles & Rights</h1>
        <p class="text-sm text-gray-400 mt-1">
            Of a user's roles the one with the highest priority that sets a right decides. Personal adjustments on the
            user's page are above every role. A user without any role has no rights (and cannot log in).
        </p>
    </div>
    {#if can('admin.roles.manage')}
        <button onclick={startNew} class="px-4 py-2 rounded-lg text-sm font-medium bg-indigo-600 text-white hover:bg-indigo-500">New role</button>
    {/if}
</div>

{#if error}
    <div class="mb-6 rounded-lg border border-red-500/30 bg-red-500/10 px-4 py-3 text-sm text-red-200 flex justify-between gap-4">
        <span>{error}</span>
        <button class="text-red-300 hover:text-white" onclick={() => (error = null)}>Dismiss</button>
    </div>
{/if}

<div class="grid grid-cols-1 lg:grid-cols-[20rem_1fr] gap-6">
    <div class="space-y-2">
        <h2 class="text-xs uppercase tracking-wider font-bold text-gray-500">Priority (highest first)</h2>
        {#each roles as role, i (role.id)}
            <div class="rounded-lg border px-3 py-2 flex items-center justify-between gap-2 cursor-pointer
                        {selected?.id === role.id ? 'border-indigo-500 bg-indigo-500/10' : 'border-white/10 bg-[#131f2d] hover:bg-white/5'}">
                <button class="text-left min-w-0 flex-1" onclick={() => select(role)}>
                    <div class="text-sm text-white font-medium truncate">{role.name}</div>
                    <div class="text-xs text-gray-500">
                        {role.adminRole ? 'every right' : role.followsDefaults ? 'follows defaults' : 'own rights only'}{role.assignToNewUsers ? ', new users' : ''}
                    </div>
                </button>
                {#if role.editable && can('admin.roles.manage')}
                    <div class="flex flex-col">
                        <button aria-label="Move up" title="Higher priority" disabled={busy || i <= 1}
                                onclick={() => run(() => moveRole(role.id, true))}
                                class="px-1 text-gray-400 hover:text-white disabled:opacity-30">
                            <svg xmlns="http://www.w3.org/2000/svg" fill="none" viewBox="0 0 24 24" stroke-width="2" stroke="currentColor" class="w-4 h-4"><path stroke-linecap="round" stroke-linejoin="round" d="m4.5 15.75 7.5-7.5 7.5 7.5" /></svg>
                        </button>
                        <button aria-label="Move down" title="Lower priority" disabled={busy || i === roles.length - 1}
                                onclick={() => run(() => moveRole(role.id, false))}
                                class="px-1 text-gray-400 hover:text-white disabled:opacity-30">
                            <svg xmlns="http://www.w3.org/2000/svg" fill="none" viewBox="0 0 24 24" stroke-width="2" stroke="currentColor" class="w-4 h-4"><path stroke-linecap="round" stroke-linejoin="round" d="m19.5 8.25-7.5 7.5-7.5-7.5" /></svg>
                        </button>
                    </div>
                {/if}
            </div>
        {/each}

        <div class="pt-6 space-y-2">
            <h2 class="text-xs uppercase tracking-wider font-bold text-gray-500">Game tags</h2>
            <p class="text-xs text-gray-400">Deny a tag in a role (e.g. "FSK 18") to hide games with it. Tags are set on the game's edit page.</p>
            {#each tags as tag (tag.id)}
                <div class="rounded-lg border border-white/10 bg-[#131f2d] px-3 py-2 flex items-center justify-between gap-2">
                    <div class="min-w-0">
                        <div class="text-sm text-white truncate">{tag.name}</div>
                        {#if tag.description}<div class="text-xs text-gray-500 truncate">{tag.description}</div>{/if}
                    </div>
                    {#if can('admin.games.manage')}
                        <div class="flex gap-2 shrink-0">
                            <button class="text-xs text-gray-400 hover:text-white" onclick={() => {
                                const n = prompt('New name', tag.name);
                                if (n !== null) run(() => updateTag(tag.id, n, tag.description));
                            }}>Rename</button>
                            <button class="text-xs text-red-300 hover:text-red-200" onclick={() => {
                                if (confirm(`Delete the tag "${tag.name}"? It is removed from all games, roles and users.`)) run(() => deleteTag(tag.id));
                            }}>Delete</button>
                        </div>
                    {/if}
                </div>
            {/each}
            {#if can('admin.games.manage')}
                <form class="space-y-2" onsubmit={(e) => {
                    e.preventDefault();
                    run(async () => { await createTag(newTagName, newTagDescription); newTagName = ''; newTagDescription = ''; });
                }}>
                    <input bind:value={newTagName} placeholder="New tag, e.g. FSK 18" required
                           class="w-full bg-[#131f2d] border border-white/10 rounded-lg px-3 py-2 text-white text-sm" />
                    <input bind:value={newTagDescription} placeholder="Description (optional)"
                           class="w-full bg-[#131f2d] border border-white/10 rounded-lg px-3 py-2 text-white text-sm" />
                    <button type="submit" disabled={busy} class="px-3 py-1.5 rounded-lg text-sm bg-white/10 text-white hover:bg-white/20">Add tag</button>
                </form>
            {/if}
        </div>
    </div>

    <div>
        {#if selected?.adminRole}
            <div class="rounded-xl border border-white/10 bg-[#131f2d] p-6 text-sm text-gray-300">
                <h2 class="text-lg font-bold text-white mb-2">{selected.name}</h2>
                The admin role has every right (also those of plugins), no limits and the highest priority. It cannot be
                changed, deleted or locked. Only admins give or take it; the last admin always keeps it
                (<span class="font-mono">--resetAdmin</span> restores it).
            </div>
        {:else if selected || isNew}
            <div class="rounded-xl border border-white/10 bg-[#131f2d] p-6 space-y-5">
                {#if selected && !selected.editable}
                    <p class="text-sm text-amber-300">This role is not below your own highest role: you can only look at it.</p>
                {/if}
                <div class="grid grid-cols-1 md:grid-cols-2 gap-4">
                    <label class="block text-sm text-gray-300">Name
                        <input bind:value={name} disabled={!editing} maxlength="50"
                               class="mt-1.5 w-full bg-[#0f1924] border border-white/10 rounded-lg px-3 py-2 text-white text-sm disabled:opacity-60" />
                    </label>
                    <label class="block text-sm text-gray-300">Description
                        <input bind:value={description} disabled={!editing}
                               class="mt-1.5 w-full bg-[#0f1924] border border-white/10 rounded-lg px-3 py-2 text-white text-sm disabled:opacity-60" />
                    </label>
                </div>
                <div class="flex flex-col gap-2 text-sm text-gray-300">
                    <label class="flex items-center gap-2">
                        <input type="checkbox" bind:checked={followsDefaults} disabled={!editing} />
                        Follows defaults: rights this role does not set are allowed if they are granted by default
                        (also new rights of plugins)
                    </label>
                    <label class="flex items-center gap-2">
                        <input type="checkbox" bind:checked={assignToNewUsers} disabled={!editing} />
                        Assign to new users (registration, admin; SSO providers can switch it off)
                    </label>
                </div>

                <RightsMatrix permissions={contentPermissions} {limits} bind:grants bind:limitValues
                              readonly={!editing} {followsDefaults} />

                {#if editing}
                    <div class="flex justify-between gap-3 pt-2">
                        <div>
                            {#if !isNew}
                                <button onclick={remove} disabled={busy} class="px-4 py-2 rounded-lg text-sm bg-red-600/20 text-red-300 hover:bg-red-600/40">Delete role</button>
                            {/if}
                        </div>
                        <button onclick={save} disabled={busy || !name.trim()} class="px-4 py-2 rounded-lg text-sm font-medium bg-indigo-600 text-white hover:bg-indigo-500 disabled:opacity-50">
                            {busy ? 'Saving...' : isNew ? 'Create role' : 'Save'}
                        </button>
                    </div>
                {/if}
            </div>
        {:else}
            <p class="text-sm text-gray-400">Select a role to see its rights.</p>
        {/if}
    </div>
</div>
