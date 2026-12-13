<script lang="ts">
    /**
     * One user with details, roles and rights
     */
    import {onMount} from 'svelte';
    import {page} from '$app/stores';
    import {goto} from '$app/navigation';
    import {createUserManager} from '$lib/users.svelte';
    import RightsMatrix from '$lib/RightsMatrix.svelte';
    import {apiErrorMessage, can} from '$lib/permissions.svelte';
    import {
        fetchDefinitions,
        fetchRoles,
        fetchUserRights,
        type Grant,
        type LimitDef,
        type PermissionDef,
        type Role,
        setUserLocked,
        setUserPersonal,
        setUserRoles,
        type UserRights
    } from '$lib/roles.svelte';

    const um = createUserManager();
    let userUUID = $derived($page.params.uuid) as string;

    let isEditing = $state(false);
    let editUsername = $state('');
    let editPassword = $state('');

    // Roles and rights
    let rights = $state<UserRights | null>(null);
    let allRoles = $state<Role[]>([]);
    let permissionDefs = $state<PermissionDef[]>([]);
    let limitDefs = $state<LimitDef[]>([]);
    let manualRoleIds = $state<string[]>([]);
    let personalGrants = $state<Record<string, Grant>>({});
    let personalLimits = $state<Record<string, number>>({});
    let rightsError = $state<string | null>(null);
    let rightsBusy = $state(false);

    const effectiveMap = $derived(Object.fromEntries((rights?.effective ?? []).map((e) => [e.key, e])));
    const ssoRoles = $derived((rights?.roles ?? []).filter((r) => r.source !== 'MANUAL'));

    /**
     * Takes over loaded rights into the form
     * @param r: UserRights rights
     */
    function applyRights(r: UserRights) {
        rights = r;
        manualRoleIds = r.roles.filter((x) => x.source === 'MANUAL').map((x) => x.roleId);
        personalGrants = { ...r.personalGrants };
        personalLimits = { ...r.personalLimits };
    }

    /**
     * Loads the rights of the user
     */
    async function loadRights() {
        try {
            const [r, roles, defs] = await Promise.all([fetchUserRights(userUUID), fetchRoles(), fetchDefinitions()]);
            allRoles = roles;
            permissionDefs = defs.permissions;
            limitDefs = defs.limits;
            applyRights(r);
        } catch (e) {
            rightsError = apiErrorMessage(e);
        }
    }

    /**
     * Runs a rights action and shows the result
     * @param action: () => Promise<UserRights | unknown> API call
     */
    async function rightsAction(action: () => Promise<UserRights | unknown>) {
        rightsBusy = true;
        rightsError = null;
        try {
            await action();
            applyRights(await fetchUserRights(userUUID));
        } catch (e) {
            rightsError = apiErrorMessage(e);
        }
        rightsBusy = false;
    }

    // Adding a role: small popup with the roles the viewer may give
    let isAddRoleOpen = $state(false);
    let roleToAdd = $state('');
    let personalOpen = $state(false);

    const canEditRoles = $derived(!!rights?.manageable && can('admin.roles.manage'));
    const addableRoles = $derived(allRoles.filter((r) => r.assignable && !manualRoleIds.includes(r.id)));
    const personalCount = $derived(Object.keys(personalGrants).length + Object.keys(personalLimits).length);

    /**
     * Name of a role
     * @param id: string role id
     * @return string name, id if unknown
     */
    function roleName(id: string): string {
        return allRoles.find((r) => r.id === id)?.name ?? 'deleted role';
    }

    /**
     * Roles change at once, no extra save button
     */
    async function addRole() {
        if (!roleToAdd) return;
        const next = [...manualRoleIds, roleToAdd];
        isAddRoleOpen = false;
        roleToAdd = '';
        await rightsAction(() => setUserRoles(userUUID, next));
    }

    /**
     * Removes a manual role from the user
     * @param id: string role id
     */
    async function removeRole(id: string) {
        await rightsAction(() => setUserRoles(userUUID, manualRoleIds.filter((x) => x !== id)));
    }
    let isSaving = $state(false);

    onMount(async () => {
        if (userUUID) {
            const info = await um.loadUserInfo(userUUID);
            if (info) {
                editUsername = info.username || '';
            }
            await loadRights();
        }
    });

    /**
     * Toggles the edit mode for the user profile
     * If entering edit mode, populates the edit fields with the current user info
     * If exiting edit mode, resets the edit fields to the current user info
     */
    function toggleEdit() {
        isEditing = !isEditing;
        if (!isEditing && um.userInfo) {
            editUsername = um.userInfo.username || '';
            editPassword = '';
        }
    }

    /**
     * Handles saving the edited user information
     */
    async function handleSaveUser() {
        isSaving = true;
        const res = await um.editUser(userUUID, {
            username: editUsername,
            password: editPassword
        });

        if (res.success) {
            isEditing = false;
            editPassword = '';
        } else if (res.error) {
            alert(res.error);
        }

        isSaving = false;
    }

    /**
     * Handles deleting the user after confirming with the admin
     */
    async function handleDeleteUser() {
        if (!confirm(`Are you sure you want to delete user "${um.userInfo?.username || userUUID}"?`)) {
            return;
        }

        const res = await um.deleteUser(userUUID);
        if (res.success) {
            goto('/users');
        } else if (res.error) {
            alert(res.error);
        }
    }
</script>

<div class="space-y-6 max-w-5xl mx-auto">
    <div class="flex flex-col md:flex-row md:items-center justify-between gap-4 border-b border-white/10 pb-4">
        <div class="flex items-center gap-4">
            <a href="/users" class="text-gray-400 hover:text-white transition-colors bg-white/5 hover:bg-white/10 px-3 py-2 rounded-lg text-sm">
                ← Back
            </a>
            <h1 class="text-2xl font-bold text-white">
                {um.userInfo?.username || 'User Details'}
                <span class="text-gray-500 text-sm ml-2 font-mono">({userUUID})</span>
            </h1>
        </div>

        {#if um.userInfo}
            <div class="flex gap-3">
                {#if isEditing}
                    <button onclick={toggleEdit} class="px-4 py-2 text-gray-400 hover:text-white bg-white/5 rounded-lg text-sm transition-colors">
                        Cancel
                    </button>
                    <button onclick={handleSaveUser} disabled={isSaving} class="px-4 py-2 bg-emerald-600 hover:bg-emerald-500 disabled:opacity-50 text-white rounded-lg text-sm font-medium transition-colors">
                        {isSaving ? 'Saving...' : 'Save Changes'}
                    </button>
                {:else}
                    <button onclick={handleDeleteUser} class="px-4 py-2 bg-red-500/10 hover:bg-red-500/20 text-red-400 border border-red-500/20 rounded-lg text-sm font-medium transition-colors">
                        Delete User
                    </button>
                    <button onclick={toggleEdit} class="px-4 py-2 bg-indigo-600 hover:bg-indigo-500 text-white rounded-lg text-sm font-medium transition-colors">
                        Edit Profile
                    </button>
                {/if}
            </div>
        {/if}
    </div>

    {#if um.isLoading}
        <div class="flex justify-center py-20">
            <div class="animate-spin rounded-full h-10 w-10 border-t-2 border-b-2 border-indigo-500"></div>
        </div>
    {:else if um.errorMessage}
        <div class="bg-red-500/10 border border-red-500/20 text-red-400 p-4 rounded-lg">
            {um.errorMessage}
        </div>
    {:else if um.userInfo}
        {#if isEditing}
            <div class="bg-[#0f1924] border border-indigo-500/30 p-6 rounded-xl mb-6 shadow-lg shadow-indigo-900/10 animate-in fade-in zoom-in-95 duration-150">
                <h2 class="text-lg font-bold text-white mb-4">Edit User Settings</h2>
                <div class="grid grid-cols-1 md:grid-cols-2 gap-6">
                    <div>
                        <label class="block text-sm font-medium text-gray-300 mb-1.5" for="editUsername">Username</label>
                        <input id="editUsername" type="text" bind:value={editUsername} class="w-full p-2.5 bg-[#131f2d] border border-white/10 rounded-lg text-white focus:border-indigo-500 outline-none text-sm"/>
                    </div>
                    <div>
                        <label class="block text-sm font-medium text-gray-300 mb-1.5" for="editPassword">New Password <span class="text-xs text-gray-500">(leave blank to keep current)</span></label>
                        <input id="editPassword" type="password" bind:value={editPassword} class="w-full p-2.5 bg-[#131f2d] border border-white/10 rounded-lg text-white focus:border-indigo-500 outline-none text-sm"/>
                    </div>
                </div>
            </div>
        {/if}
        <div class="grid grid-cols-1 md:grid-cols-2 gap-6">
            <div class="bg-[#131f2d] p-5 rounded-lg border border-white/10 shadow-sm">
                <h3 class="text-xs uppercase text-gray-500 font-bold mb-4 tracking-wider">Friends ({um.userInfo.friends?.length || 0})</h3>
                {#if !um.userInfo.friends || um.userInfo.friends.length === 0}
                    <p class="text-sm text-gray-500 italic">No friends found.</p>
                {:else}
                    <ul class="space-y-2 max-h-64 overflow-y-auto pr-2">
                        {#each um.userInfo.friends as friend}
                            <li class="text-gray-300 text-sm bg-white/5 px-3 py-2 rounded border border-white/5">
                                {friend}
                            </li>
                        {/each}
                    </ul>
                {/if}
            </div>

            <div class="bg-[#131f2d] p-5 rounded-lg border border-white/10 shadow-sm">
                <h3 class="text-xs uppercase text-gray-500 font-bold mb-4 tracking-wider">Owned Games ({um.userInfo.ownedGames?.length || 0})</h3>
                {#if !um.userInfo.ownedGames || um.userInfo.ownedGames.length === 0}
                    <p class="text-sm text-gray-500 italic">No games owned.</p>
                {:else}
                    <div class="max-h-64 overflow-y-auto space-y-2 pr-2">
                        {#each um.userInfo.ownedGames as game}
                            <div class="text-gray-300 text-sm bg-white/5 px-3 py-2 rounded border border-white/5 flex items-center gap-2">
                                {game}
                            </div>
                        {/each}
                    </div>
                {/if}
            </div>

            <div class="bg-[#131f2d] p-5 rounded-lg border border-white/10 shadow-sm">
                <h3 class="text-xs uppercase text-gray-500 font-bold mb-4 tracking-wider">Profile Comments</h3>
                {#if !um.userInfo.comments || Object.keys(um.userInfo.comments).length === 0}
                    <p class="text-sm text-gray-500 italic">No comments on this profile.</p>
                {:else}
                    <div class="max-h-64 overflow-y-auto space-y-3 pr-2">
                        {#each Object.entries(um.userInfo.comments) as [writer, text]}
                            <div class="bg-[#0f1924] p-3 rounded-lg border border-white/5">
                                <span class="text-xs text-indigo-400 font-bold block mb-1">{writer}</span>
                                <p class="text-sm text-gray-300">{text}</p>
                            </div>
                        {/each}
                    </div>
                {/if}
            </div>

        </div>
    {/if}

    {#if rights}
        <section class="bg-[#131f2d] p-5 rounded-lg border border-white/10 space-y-5">
            <div class="flex flex-col md:flex-row md:items-center justify-between gap-3">
                <div>
                    <h2 class="text-lg font-bold text-white">Roles & Rights</h2>
                    <p class="text-xs text-gray-400">
                        {rights.admin ? 'Admin: every right, no limits.' : rights.locked ? 'Cannot log in (locked or no role).' : 'Can log in.'}
                        {rights.ssoAccount ? ' SSO account (no password login).' : ''}
                        {#if !rights.manageable} You cannot change this user (not below your highest role).{/if}
                    </p>
                </div>
                {#if rights.manageable && !rights.admin && (can('moderation.users.lock') || can('admin.roles.manage'))}
                    <button disabled={rightsBusy} onclick={() => rightsAction(() => setUserLocked(userUUID, rights!.personalGrants['account.login'] !== 'DENY'))}
                            class="px-4 py-2 rounded-lg text-sm font-medium {rights.personalGrants['account.login'] === 'DENY' ? 'bg-emerald-600 hover:bg-emerald-500 text-white' : 'bg-red-600/20 text-red-300 hover:bg-red-600/40'}">
                        {rights.personalGrants['account.login'] === 'DENY' ? 'Unlock account' : 'Lock account'}
                    </button>
                {/if}
            </div>

            {#if rightsError}
                <div class="rounded-lg border border-red-500/30 bg-red-500/10 px-4 py-3 text-sm text-red-200">{rightsError}</div>
            {/if}

            <div>
                <h3 class="text-xs uppercase text-gray-500 font-bold mb-2 tracking-wider">Roles</h3>
                <div class="flex flex-wrap items-center gap-2">
                    {#each manualRoleIds as id (id)}
                        {@const role = allRoles.find((r) => r.id === id)}
                        <span class="flex items-center gap-1.5 pl-3 pr-1.5 py-1 rounded-md border border-indigo-500/40 bg-indigo-500/10 text-sm text-white">
                            {roleName(id)}
                            {#if canEditRoles && role?.assignable}
                                <button aria-label="Remove role {roleName(id)}" title="Remove" disabled={rightsBusy}
                                        onclick={() => removeRole(id)}
                                        class="p-0.5 rounded text-red-400 hover:bg-red-500/20 disabled:opacity-40">
                                    <svg xmlns="http://www.w3.org/2000/svg" fill="none" viewBox="0 0 24 24" stroke-width="2.5" stroke="currentColor" class="w-3.5 h-3.5">
                                        <path stroke-linecap="round" stroke-linejoin="round" d="M6 18 18 6M6 6l12 12" />
                                    </svg>
                                </button>
                            {/if}
                        </span>
                    {/each}
                    {#each ssoRoles as r (r.roleId + r.source)}
                        <span class="px-3 py-1 rounded-md border border-white/10 bg-white/5 text-sm text-gray-300" title="From SSO: change the group mapping instead">
                            {r.name} <span class="text-xs text-gray-500">(SSO)</span>
                        </span>
                    {/each}
                    {#if manualRoleIds.length === 0 && ssoRoles.length === 0}
                        <span class="text-sm text-gray-500 italic">No roles: this user cannot log in.</span>
                    {/if}
                    {#if canEditRoles && addableRoles.length > 0}
                        <div class="relative">
                            <button onclick={() => { roleToAdd = addableRoles[0]?.id ?? ''; isAddRoleOpen = !isAddRoleOpen; }}
                                    class="px-3 py-1 rounded-md border border-dashed border-white/20 text-sm text-gray-300 hover:text-white hover:border-white/40">
                                Add role
                            </button>
                            {#if isAddRoleOpen}
                                <div class="absolute z-20 mt-2 left-0 w-64 rounded-lg border border-white/10 bg-[#1c2a38] shadow-xl p-3 space-y-2">
                                    <select bind:value={roleToAdd} class="w-full bg-[#0f1924] border border-white/10 rounded-lg px-2 py-1.5 text-white text-sm">
                                        {#each addableRoles as r (r.id)}
                                            <option value={r.id}>{r.name}</option>
                                        {/each}
                                    </select>
                                    <div class="flex justify-end gap-2">
                                        <button onclick={() => (isAddRoleOpen = false)} class="px-2 py-1 text-xs text-gray-400 hover:text-white">Cancel</button>
                                        <button onclick={addRole} disabled={!roleToAdd || rightsBusy}
                                                class="px-3 py-1 rounded text-xs font-medium bg-indigo-600 text-white hover:bg-indigo-500 disabled:opacity-50">Add</button>
                                    </div>
                                </div>
                            {/if}
                        </div>
                    {/if}
                </div>
            </div>

            <div class="rounded-lg border border-white/10">
                <button class="w-full px-4 py-3 flex items-center justify-between text-left hover:bg-white/5"
                        onclick={() => (personalOpen = !personalOpen)}>
                    <span class="text-xs uppercase text-gray-400 font-bold tracking-wider">
                        Personal adjustments (above every role){personalCount > 0 ? ` - ${personalCount} set` : ''}
                    </span>
                    <svg xmlns="http://www.w3.org/2000/svg" fill="none" viewBox="0 0 24 24" stroke-width="2" stroke="currentColor"
                         class="w-4 h-4 text-gray-400 transition-transform {personalOpen ? 'rotate-180' : ''}">
                        <path stroke-linecap="round" stroke-linejoin="round" d="m19.5 8.25-7.5 7.5-7.5-7.5" />
                    </svg>
                </button>
                {#if personalOpen}
                <div class="p-4 border-t border-white/10">
                <RightsMatrix permissions={permissionDefs} limits={limitDefs} bind:grants={personalGrants} bind:limitValues={personalLimits}
                              readonly={!rights.manageable || !can('admin.roles.manage')} effective={effectiveMap} />
                {#if rights.manageable && can('admin.roles.manage')}
                    <button disabled={rightsBusy} onclick={() => rightsAction(() => setUserPersonal(userUUID, personalGrants, personalLimits))}
                            class="mt-3 px-4 py-2 rounded-lg text-sm font-medium bg-indigo-600 text-white hover:bg-indigo-500 disabled:opacity-50">Save adjustments</button>
                {/if}
                </div>
                {/if}
            </div>
        </section>
    {/if}
</div>
