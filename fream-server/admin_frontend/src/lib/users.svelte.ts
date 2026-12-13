import {apiFetch} from './api';

/**
 * Represents a user with their associated properties
 */
export type User = {
    uuid: string;
    username: string;
    roles: string;
    profilePictureMediaId?: string | null;
};

/**
 * Represents detailed information about a user, including their friends, owned games and comments
 */
export type UserDetails = {
    uuid: string;
    username: string;
    roles: string[];
    friends: string[];
    ownedGames: string[];
    comments: Record<string, string>;
    profilePictureMediaId?: string | null;
};

/**
 * Represents the payload required to create a new user, including username, password and roles
 */
export type NewUserPayload = {
    username: string;
    password: string;
};

/**
 * Represents the payload required to edit an existing user, including username, optional password and roles
 */
export type EditUserPayload = {
    username: string;
    password?: string;
};

/**
 * Creates a user manager to handle the state and operations related to users
 * @return object containing state and methods for managing users
 */
export function createUserManager() {
    let users = $state<User[]>([]);
    let userInfo = $state<UserDetails | null>(null);
    let isLoading = $state(true);
    let errorMessage = $state('');
    let searchQuery = $state('');

    let filteredUsers = $derived(
        users.filter(user => {
            const query = searchQuery.toLowerCase();
            const matchesUsername = user.username?.toLowerCase().includes(query);
            const matchesRoles = user.roles?.toLowerCase().includes(query);
            return matchesUsername || matchesRoles;
        })
    );

    /**
     * Helper-Method: Fetches the list of users from the API and updates the state
     */
    async function loadUsers() {
        isLoading = true;
        try {
            const data = await apiFetch<Record<string, Omit<User, 'uuid'>>>('/user/list');
            users = Object.entries(data || {}).map(([uuid, info]) => ({
                uuid,
                ...info
            }));
        } catch (e) {
            console.error("User Loading Error: ", e);
        } finally {
            isLoading = false;
        }
    }

    /**
     * Helper-Method: Fetches detailed information about a specific user by their UUID and updates the state
     * @param uuid: string
     * @return Promise<UserDetails | null>
     */
    async function loadUserInfo(uuid: string): Promise<UserDetails | null> {
        isLoading = true;
        errorMessage = '';
        userInfo = null;
        try {
            const params = new URLSearchParams({ userUUID: uuid });
            userInfo = await apiFetch<UserDetails>(`/user/information?${params.toString()}`);
            return userInfo;
        } catch (e: any) {
            console.error("Error on Loading User Details:", e);
            errorMessage = e.message || "Server error while loading user details.";
            return null;
        } finally {
            isLoading = false;
        }
    }

    /**
     * Helper-Method: Adds a new user with the specified payload, updating the state upon success
     * @param payload: NewUserPayload
     * @return Promise<{ success: boolean; error?: string }>
     */
    async function addUser(payload: NewUserPayload): Promise<{ success: boolean; error?: string }> {
        if (!payload.username || !payload.password) {
            return { success: false, error: "Please fill out all required fields." };
        }

        try {
            // add user to backend
            await apiFetch('/user/add', {
                method: 'POST',
                body: JSON.stringify(payload)
            });
            // reload users after change
            await loadUsers();
            return { success: true };
        } catch (e: any) {
            console.error("Error adding user:", e);
            return { success: false, error: e.message || "Error adding user." };
        }
    }

    /**
     * Helper-Method: Edits an existing user identified by their UUID with the specified payload,
     * updating the state upon success
     * @param uuid: string
     * @param payload: EditUserPayload
     * @return Promise<{ success: boolean; error?: string }>
     */
    async function editUser(uuid: string, payload: EditUserPayload): Promise<{ success: boolean; error?: string }> {
        try {
            // edit user in backend
            const params = new URLSearchParams({ userUUID: uuid });
            await apiFetch(`/user/edit?${params.toString()}`, {
                method: 'POST',
                body: JSON.stringify(payload)
            });
            // reload current user info
            await loadUserInfo(uuid);
            // reload all users
            await loadUsers();
            return { success: true };
        } catch (e: any) {
            console.error("Error updating user:", e);
            return { success: false, error: e.message || "Error updating user." };
        }
    }

    /**
     * Helper-Method: Deletes a user identified by their UUID, updating the state upon success
     * @param uuid: string
     * @return Promise<{ success: boolean; error?: string }>
     */
    async function deleteUser(uuid: string): Promise<{ success: boolean; error?: string }> {
        try {
            // delete user in backend
            const params = new URLSearchParams({ userUUID: uuid });
            await apiFetch(`/user/delete?${params.toString()}`, { method: 'POST' });
            // reload users after change
            await loadUsers();
            return { success: true };
        } catch (e: any) {
            console.error("Error deleting user:", e);
            return { success: false, error: e.message || "Error deleting user." };
        }
    }

    return {
        get users() { return users; },
        get userInfo() { return userInfo; },
        get filteredUsers() { return filteredUsers; },
        get isLoading() { return isLoading; },
        get errorMessage() { return errorMessage; },
        get searchQuery() { return searchQuery; },
        set searchQuery(v) { searchQuery = v; },

        loadUsers,
        loadUserInfo,
        addUser,
        editUser,
        deleteUser
    };
}