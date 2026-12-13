import {apiFetch} from './api';

/**
 * A page a plugin adds to the navigation, AdminPage in the plugin API
 */
export type PluginPage = {
    pluginId: string;
    pluginName: string;
    key: string;
    title: string;
    /**
     * The page itself, served from the plugin's jar
     */
    url: string;
    /**
     * Endpoint answering {"count": n}, or null
     */
    badge: string | null;
};

const state = $state<{ pages: PluginPage[]; counts: Record<string, number> }>({ pages: [], counts: {} });

export const pluginPages = state;

/**
 * Route key of a plugin page
 * @param p: PluginPage page
 * @return string plugin and page key
 */
export function pageId(p: PluginPage): string {
    return `${p.pluginId}/${p.key}`;
}

/**
 * Plugin page by plugin and key
 * @param pluginId: string plugin
 * @param key: string page key
 * @return PluginPage | undefined page, undefined if missing
 */
export function findPage(pluginId: string, key: string): PluginPage | undefined {
    return state.pages.find((p) => p.pluginId === pluginId && p.key === key);
}

/**
 * The pages of running plugins the admin may open
 */
export async function loadPluginPages(): Promise<void> {
    try {
        state.pages = await apiFetch<PluginPage[]>('/admin/plugin-pages');
    } catch {
        state.pages = [];
    }
    await refreshBadges();
}

/**
 * Asks every page with a counter for its number, errors leave the old number
 */
export async function refreshBadges(): Promise<void> {
    const token = localStorage.getItem('token');
    await Promise.all(state.pages.filter((p) => p.badge).map(async (p) => {
        try {
            const res = await fetch(p.badge!, { headers: token ? { Authorization: `Bearer ${token}` } : {} });
            if (!res.ok) return;
            const body = await res.json();
            const n = Number(body?.count);
            state.counts[pageId(p)] = Number.isFinite(n) && n > 0 ? n : 0;
        } catch {
            /* keep the last number */
        }
    }));
}

/**
 * Forgets the pages on logout
 */
export function clearPluginPages(): void {
    state.pages = [];
    state.counts = {};
}
