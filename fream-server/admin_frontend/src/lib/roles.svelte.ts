import {apiFetch} from './api';

export type Grant = 'ALLOW' | 'DENY';

export type PermissionDef = { key: string; name: string; description: string; grantedByDefault: boolean; group: string };
export type LimitDef = { key: string; name: string; description: string; defaultValue: number; unit: string; group: string };

/**
 * Role as the backend sends it
 */
export type Role = {
    id: string;
    name: string;
    description: string;
    priority: number;
    adminRole: boolean;
    followsDefaults: boolean;
    assignToNewUsers: boolean;
    grants: Record<string, Grant>;
    limits: Record<string, number>;
    editable: boolean;
    assignable: boolean;
};

/**
 * Body to create or change a role
 */
export type RoleForm = {
    name?: string;
    description?: string;
    followsDefaults?: boolean;
    assignToNewUsers?: boolean;
    grants?: Record<string, Grant>;
    limits?: Record<string, number>;
};

/**
 * Roles, personal adjustments and effective rights of a user
 */
export type UserRights = {
    userId: string;
    username: string;
    ssoAccount: boolean;
    admin: boolean;
    locked: boolean;
    roles: { roleId: string; name: string; source: string; priority: number }[];
    personalGrants: Record<string, Grant>;
    personalLimits: Record<string, number>;
    effective: { key: string; allowed: boolean; decidedBy: string }[];
    limits: Record<string, number>;
    manageable: boolean;
};

export type Tag = { id: string; name: string; description: string };

/**
 * Display name of a permission group
 * @param group: string
 * @return string
 */
export function groupName(group: string): string {
    if (group === 'content.library') return 'Content: libraries';
    if (group === 'content.tag') return 'Content: tags';
    if (group.startsWith('plugin:')) return 'Plugin ' + group.substring('plugin:'.length);
    const names: Record<string, string> = {
        account: 'Account', profile: 'Profile', devices: 'Devices', store: 'Games', game: 'Games', runtime: 'Games',
        savegame: 'Games', comment: 'Comments', friends: 'Social', users: 'Social', chat: 'Chat', call: 'Calls',
        multiplayer: 'Multiplayer', remoteplay: 'Remote Play', moderation: 'Moderation', admin: 'Administration'
    };
    return names[group] ?? group;
}

/**
 * All rights and limits
 * @return Promise<object> rights and limits
 */
export async function fetchDefinitions(): Promise<{ permissions: PermissionDef[]; limits: LimitDef[] }> {
    return apiFetch('/admin/permissions');
}

/**
 * All roles
 * @return Promise<Role[]> roles
 */
export const fetchRoles = () => apiFetch<Role[]>('/admin/roles');
/**
 * Creates a role
 * @param form: RoleForm role data
 * @return Promise<Role> role
 */
export const createRole = (form: RoleForm) => apiFetch<Role>('/admin/roles', { method: 'POST', body: JSON.stringify(form) });
/**
 * Changes a role
 * @param id: string role id
 * @param form: RoleForm role data
 * @return Promise<Role> role
 */
export const updateRole = (id: string, form: RoleForm) => apiFetch<Role>(`/admin/roles/${id}`, { method: 'PUT', body: JSON.stringify(form) });
/**
 * Deletes a role
 * @param id: string role id
 */
export const deleteRole = (id: string) => apiFetch(`/admin/roles/${id}`, { method: 'DELETE' });
/**
 * Moves a role up or down
 * @param id: string role id
 * @param up: boolean direction
 * @return Promise<Role[]> roles in new order
 */
export const moveRole = (id: string, up: boolean) => apiFetch<Role[]>(`/admin/roles/${id}/move?up=${up}`, { method: 'POST' });

/**
 * Rights of a user
 * @param id: string user id
 * @return Promise<UserRights> rights
 */
export const fetchUserRights = (id: string) => apiFetch<UserRights>(`/admin/users/${id}/rights`);
/**
 * Sets the manual roles of a user
 * @param id: string user id
 * @param roleIds: string[] roles
 * @return Promise<UserRights> rights
 */
export const setUserRoles = (id: string, roleIds: string[]) =>
    apiFetch<UserRights>(`/admin/users/${id}/roles`, { method: 'PUT', body: JSON.stringify({ roleIds }) });
/**
 * Sets personal adjustments
 * @param id: string user id
 * @param grants: Record<string, Grant> right to grant
 * @param limits: Record<string, number> limit to value
 * @return Promise<UserRights> rights
 */
export const setUserPersonal = (id: string, grants: Record<string, Grant>, limits: Record<string, number>) =>
    apiFetch<UserRights>(`/admin/users/${id}/personal`, { method: 'PUT', body: JSON.stringify({ grants, limits }) });
/**
 * Locks or unlocks a user
 * @param id: string user id
 * @param value: boolean locked
 */
export const setUserLocked = (id: string, value: boolean) => apiFetch(`/admin/users/${id}/lock?value=${value}`, { method: 'POST' });

/**
 * All tags
 * @return Promise<Tag[]> tags
 */
export const fetchTags = () => apiFetch<Tag[]>('/gm/tags');
/**
 * Creates a tag
 * @param name: string unique name
 * @param description: string text
 * @return Promise<Tag> tag
 */
export const createTag = (name: string, description: string) =>
    apiFetch<Tag>('/admin/tags', { method: 'POST', body: JSON.stringify({ name, description }) });
/**
 * Changes a tag
 * @param id: string tag id
 * @param name: string unique name
 * @param description: string text
 * @return Promise<Tag> tag
 */
export const updateTag = (id: string, name: string, description: string) =>
    apiFetch<Tag>(`/admin/tags/${id}`, { method: 'PUT', body: JSON.stringify({ name, description }) });
/**
 * Deletes a tag
 * @param id: string tag id
 */
export const deleteTag = (id: string) => apiFetch(`/admin/tags/${id}`, { method: 'DELETE' });
/**
 * Sets the tags of a game
 * @param gameId: string game id
 * @param tagIds: string[] tags
 */
export const setGameTags = (gameId: string, tagIds: string[]) =>
    apiFetch(`/admin/games/${gameId}/tags`, { method: 'PUT', body: JSON.stringify(tagIds) });
