import {apiFetch} from './api';

/**
 * What the logged-in admin may do, from /api/user/permissions, the UI hides what they may not
 */
const state = $state<{ loaded: boolean; admin: boolean; permissions: string[]; limits: Record<string, number> }>({
    loaded: false,
    admin: false,
    permissions: [],
    limits: {}
});

export const myRights = state;

/**
 * Loads the rights of the logged in admin
 */
export async function loadMyPermissions(): Promise<void> {
    const me = await apiFetch<{ admin: boolean; permissions: string[]; limits: Record<string, number> }>('/user/permissions');
    state.admin = me.admin;
    state.permissions = me.permissions;
    state.limits = me.limits;
    state.loaded = true;
}

/**
 * Forgets the rights on logout
 */
export function clearMyPermissions(): void {
    state.loaded = false;
    state.admin = false;
    state.permissions = [];
    state.limits = {};
}

/**
 * Logged in admin has a right
 * @param permission: string right key
 * @return boolean true if allowed
 */
export function can(permission: string): boolean {
    return state.admin || state.permissions.includes(permission);
}

/**
 * Message of an API error, "API Error: 403  - {json}": the JSON's message if there is one
 * @param error: unknown
 * @return string
 */
export function apiErrorMessage(error: unknown): string {
    const text = error instanceof Error ? error.message : String(error);
    const json = text.indexOf('{');
    if (json >= 0) {
        try {
            const body = JSON.parse(text.slice(json));
            if (body.message) return body.message;
        } catch { /* plain text */ }
    }
    return text;
}
