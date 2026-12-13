import { apiFetch } from './api';

const BASE_URL = (import.meta.env?.VITE_API_BASE_URL || '').replace(/\/$/, '');

/**
 * Platform a game runs on natively, e.g. Windows or a console
 */
export type Platform = { id: string; name: string };

/**
 * Where a platform is used, a used platform cannot be deleted
 */
export type PlatformUsage = { games: number; libraries: number; executors: number };

const state = $state<{ list: Platform[]; loaded: boolean }>({ list: [], loaded: false });

/**
 * The platforms of the server, shared by every page, sorted by name
 */
export const platforms = state;

/**
 * Loads all platforms
 */
export async function loadPlatforms(): Promise<void> {
    try {
        state.list = await apiFetch<Platform[]>('/platforms');
    } catch {
        state.list = [];
    }
    state.loaded = true;
}

/**
 * Loads the platforms once, pages that only need the names call this
 */
export async function ensurePlatforms(): Promise<void> {
    if (!state.loaded) await loadPlatforms();
}

/**
 * Name of a platform
 * @param id: string | null | undefined platform id
 * @return string name, empty if unknown
 */
export function platformName(id: string | null | undefined): string {
    if (!id) return '';
    return state.list.find((p) => p.id === id)?.name ?? '';
}

/**
 * Where each platform is used
 * @return Promise<Record<string, PlatformUsage>> platform id to usage
 */
export async function fetchUsage(): Promise<Record<string, PlatformUsage>> {
    try {
        return await apiFetch<Record<string, PlatformUsage>>('/platforms/usage');
    } catch {
        return {};
    }
}

/**
 * Helper Method: Calls the platform endpoints, answers with the status and the JSON body, errors included
 * @param method: string
 * @param path: string
 * @param body: unknown
 * @return Promise<{ status: number; json: any }>
 */
async function call(method: string, path: string, body?: unknown): Promise<{ status: number; json: any }> {
    const token = localStorage.getItem('token');
    const headers: Record<string, string> = { 'Content-Type': 'application/json' };
    if (token) headers.Authorization = `Bearer ${token}`;
    const res = await fetch(`${BASE_URL}/api/gm${path}`, {
        method,
        headers,
        body: body === undefined ? undefined : JSON.stringify(body)
    });
    const text = await res.text().catch(() => '');
    let json: any = null;
    try {
        json = text ? JSON.parse(text) : null;
    } catch {
        json = { message: text };
    }
    return { status: res.status, json };
}

/**
 * Creates a platform
 * @param name: string unique name
 * @return Promise<{ ok: boolean, error?: string }> result
 */
export async function createPlatform(name: string): Promise<{ ok: boolean; error?: string }> {
    const res = await call('POST', '/platforms', { name });
    if (res.status !== 200) return { ok: false, error: res.json?.message || `HTTP ${res.status}` };
    await loadPlatforms();
    return { ok: true };
}

/**
 * Renames a platform
 * @param id: string platform id
 * @param name: string new unique name
 * @return Promise<{ ok: boolean, error?: string }> result
 */
export async function renamePlatform(id: string, name: string): Promise<{ ok: boolean; error?: string }> {
    const res = await call('PUT', `/platforms/${id}`, { name });
    if (res.status !== 200) return { ok: false, error: res.json?.message || `HTTP ${res.status}` };
    await loadPlatforms();
    return { ok: true };
}

/**
 * Deletes a platform, a used one is refused with its usage
 * @param id: string
 * @return Promise<object>
 */
export async function deletePlatform(id: string): Promise<{ ok: boolean; usage?: PlatformUsage; error?: string }> {
    const res = await call('DELETE', `/platforms/${id}`);
    if (res.status === 409) {
        return { ok: false, usage: { games: res.json.games, libraries: res.json.libraries, executors: res.json.executors } };
    }
    if (res.status !== 204) return { ok: false, error: res.json?.error || `HTTP ${res.status}` };
    await loadPlatforms();
    return { ok: true };
}

/**
 * "3 games, 1 library" style text for a usage
 * @param u: PlatformUsage
 * @return string
 */
export function usageText(u: PlatformUsage): string {
    const parts: string[] = [];
    if (u.games) parts.push(`${u.games} ${u.games === 1 ? 'game' : 'games'}`);
    if (u.libraries) parts.push(`${u.libraries} ${u.libraries === 1 ? 'library' : 'libraries'} (default)`);
    if (u.executors) parts.push(`${u.executors} ${u.executors === 1 ? 'executor' : 'executors'}`);
    return parts.join(', ');
}
