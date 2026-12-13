<script lang="ts">
    /**
     * Users page, view, add and delete users
     */
    import {onMount} from 'svelte';
    import {createUserManager} from '$lib/users.svelte';

    const um = createUserManager();

    let isAddModalOpen = $state(false);
    let newUsername = $state('');
    let newPassword = $state('');
    let isAddingUser = $state(false);

    onMount(() => {
        um.loadUsers();
    });

    /**
     * Opens the modal for adding a new user and resets the form fields
     */
    function openAddModal() {
        newUsername = '';
        newPassword = '';
        isAddModalOpen = true;
    }

    /**
     * Closes the modal for adding a new user
     */
    function closeAddModal() {
        isAddModalOpen = false;
    }

    /**
     * Handles the submission of the new user form
     * @param e: Event form submission event
     */
    async function submitNewUser(e: Event) {
        e.preventDefault();
        isAddingUser = true;

        const res = await um.addUser({
            username: newUsername,
            password: newPassword
        });

        if (res.success) {
            closeAddModal();
        } else if (res.error) {
            alert(res.error);
        }

        isAddingUser = false;
    }

    /**
     * Parses the roles input into an array of strings
     * @param roles: string[] | string | undefined roles input, which can be a string, an array of strings, or undefined
     */
    function getRolesList(roles: string[] | string | undefined): string[] {
        if (!roles) return [];
        if (Array.isArray(roles)) return roles;
        return roles.split(',').map(r => r.trim()).filter(Boolean);
    }
</script>

<div class="space-y-6">
    <div class="flex flex-col md:flex-row justify-between items-start md:items-center gap-4">
        <div>
            <h1 class="text-3xl font-bold text-white tracking-tight">User Management</h1>
            <p class="text-gray-400 mt-1">Manage accounts, assign roles, and inspect profiles.</p>
        </div>

        <div class="flex items-center gap-4 w-full md:w-auto">
            <div class="relative flex-1 md:w-72">
                <input
                        type="text"
                        bind:value={um.searchQuery}
                        placeholder="Search users or roles..."
                        class="w-full p-2 pl-4 bg-[#131f2d] border border-white/10 rounded-lg text-white placeholder-gray-500 outline-none focus:border-indigo-500 focus:ring-1 focus:ring-indigo-500 transition-all text-sm"
                />
                {#if um.searchQuery}
                    <button onclick={() => um.searchQuery = ''} class="absolute right-3 top-2 text-gray-400 hover:text-white text-sm">✕</button>
                {/if}
            </div>

            <button
                    onclick={openAddModal}
                    class="bg-emerald-600 hover:bg-emerald-500 text-white px-4 py-2 rounded-lg font-medium text-sm transition-colors whitespace-nowrap shadow-lg shadow-emerald-900/20"
            >
                + Add User
            </button>
        </div>
    </div>

    <div class="overflow-x-auto bg-[#131f2d] rounded-lg border border-white/10 shadow-sm">
        {#if um.filteredUsers.length === 0 && !um.isLoading}
            <div class="flex items-center justify-center py-12">
                <h2 class="text-gray-400 font-medium">{um.searchQuery ? 'No users match your search.' : 'No users found.'}</h2>
            </div>
        {:else}
            <table class="w-full text-left border-collapse">
                <thead class="bg-[#1c2a38] text-gray-300 uppercase text-xs font-semibold">
                <tr>
                    <th class="px-6 py-4">Username</th>
                    <th class="px-6 py-4">Roles</th>
                    <th class="px-6 py-4 text-right">Action</th>
                </tr>
                </thead>
                <tbody class="divide-y divide-white/10 text-white">
                {#if um.isLoading}
                    <tr><td colspan="3" class="px-6 py-8 text-center text-gray-400">Loading Users...</td></tr>
                {:else}
                    {#each um.filteredUsers as user}
                        {@const roles = getRolesList(user.roles)}
                        <tr class="hover:bg-white/5 transition-colors group">
                            <td class="px-6 py-4 font-medium text-white">{user.username}</td>
                            <td class="px-6 py-4">
                                {#if roles.length > 0}
                                    <div class="flex flex-wrap gap-2">
                                        {#each roles as role}
                                            <span class="px-2 py-1 {role === 'ADMIN' ? 'bg-red-500/10 text-red-400 border-red-500/20' : 'bg-indigo-500/10 text-indigo-300 border-indigo-500/20'} border rounded text-xs font-medium">
                                                {role}
                                            </span>
                                        {/each}
                                    </div>
                                {:else}
                                    <span class="text-xs text-gray-500 italic">No roles</span>
                                {/if}
                            </td>
                            <td class="px-6 py-4 text-right">
                                <a
                                        href="/users/{user.uuid}"
                                        class="bg-white/10 hover:bg-white/20 text-white px-4 py-2 rounded-md font-medium text-sm transition-colors inline-block"
                                >
                                    Details
                                </a>
                            </td>
                        </tr>
                    {/each}
                {/if}
                </tbody>
            </table>
        {/if}
    </div>
</div>

{#if isAddModalOpen}
    <div class="fixed inset-0 z-50 flex items-center justify-center p-4">
        <button
                class="absolute inset-0 w-full h-full bg-black/60 backdrop-blur-sm cursor-default border-none"
                onclick={closeAddModal}
                onkeydown={(e) => { if (e.key === 'Escape') closeAddModal(); }}
                aria-label="Close Modal"
        ></button>

        <div
                class="bg-[#131f2d] relative z-10 w-full max-w-md rounded-2xl shadow-2xl border border-white/10 flex flex-col overflow-hidden animate-in fade-in zoom-in-95 duration-200"
                role="dialog"
                aria-modal="true"
                tabindex="-1"
        >
            <div class="p-6 border-b border-white/10 flex justify-between items-center bg-[#1c2a38]">
                <h2 class="text-xl font-bold text-white">Create New User</h2>
                <button onclick={closeAddModal} class="text-gray-400 hover:text-white transition-colors">✕</button>
            </div>

            <form class="p-6 space-y-4 bg-[#0f1924]" onsubmit={submitNewUser}>
                <div>
                    <label class="block text-sm font-medium text-gray-300 mb-1.5" for="username">Username</label>
                    <input
                            id="username"
                            type="text"
                            bind:value={newUsername}
                            required
                            placeholder="Enter username"
                            class="w-full p-3 bg-[#131f2d] border border-white/10 rounded-lg text-white outline-none focus:border-indigo-500 transition-all text-sm"
                    />
                </div>

                <div>
                    <label class="block text-sm font-medium text-gray-300 mb-1.5" for="password">Password</label>
                    <input
                            id="password"
                            type="password"
                            bind:value={newPassword}
                            required
                            placeholder="Enter password"
                            class="w-full p-3 bg-[#131f2d] border border-white/10 rounded-lg text-white outline-none focus:border-indigo-500 transition-all text-sm"
                    />
                </div>

                <p class="text-xs text-gray-400">New users get the roles marked "assign to new users" (Roles page); change them on the user's page.</p>

                <div class="pt-4 flex justify-end gap-3 border-t border-white/10 -mx-6 -mb-6 p-4 bg-[#1c2a38]">
                    <button type="button" onclick={closeAddModal} class="px-5 py-2 text-gray-400 hover:text-white rounded-lg text-sm transition-colors">
                        Cancel
                    </button>
                    <button type="submit" disabled={isAddingUser} class="bg-emerald-600 hover:bg-emerald-500 disabled:opacity-50 text-white px-5 py-2 rounded-lg text-sm font-medium transition-colors">
                        {isAddingUser ? 'Creating...' : 'Create User'}
                    </button>
                </div>
            </form>
        </div>
    </div>
{/if}