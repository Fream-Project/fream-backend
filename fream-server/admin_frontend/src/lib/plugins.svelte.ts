import {apiFetch, apiUpload} from './api';

/**
 * A setting of a plugin, a secret one comes without value, only whether it is set
 */
export type PluginSetting = { key: string; name: string; value: string; defaultValue: string; secret?: boolean; isSet?: boolean };

/**
 * Plugin as the admin list shows it
 */
export type PluginItem = {
    id: string;
    name: string;
    version: string;
    author: string;
    description: string;
    state: 'ENABLED' | 'DISABLED' | 'WAITING_FOR_DEPENDENCY' | 'REJECTED';
    problems: string[];
    requiredApi: string;
    requiredBackend: string;
    requiredClient: string;
    dependencies: { pluginId: string; versions: string; optional: boolean }[];
    permissions: { key: string; name: string; description: string }[];
    hasClientPart: boolean;
    clientRequired: boolean;
    hasConfigPage: boolean;
    configPage: string;
    kind: PluginKind;
    origin: { repository: string; autoUpdate: boolean; repositoryPresent: boolean } | null;
    settings: PluginSetting[];
};

export type SignatureStatus = 'SIGNED_TRUSTED' | 'SIGNED_UNKNOWN_KEY' | 'UNSIGNED' | 'SIGNATURE_INVALID' | 'SIGNATURE_LOST';

/**
 * What the launcher decided for a jar
 */
export type LaunchRecord = {
    id: string;
    name: string;
    version: string;
    sha256: string;
    signature: SignatureStatus;
    signedBy: string | null;
    trustedKeyName: string | null;
    acceptedSha256: string | null;
    loaded: boolean;
    problems: string[];
    warnings: string[];
    installedNow: boolean;
};

/**
 * Launcher state of the last start
 */
export type LaunchState = {
    plugins: Record<string, LaunchRecord>;
    stagingProblems: Record<string, string[]>;
    warnings: string[];
    decidedAt: string | null;
    pendingRemoval: string[];
    confirmations: Record<string, string>;
};

export type StagedJar = { fileName: string; id: string; name: string; version: string; signed: boolean };

export type PluginKind = 'server' | 'client' | 'client-server';

/**
 * Plugin offered by a repository
 */
export type RepositoryOffer = {
    repository: string;
    id: string;
    name: string | null;
    description: string | null;
    author: string | null;
    kind: PluginKind;
    latestCompatible: string | null;
    versions: string[];
    permissions: { key: string; name: string | null; description: string | null }[];
    installedVersion: string | null;
    updateAvailable: boolean;
    installedFromHere: boolean;
};

/**
 * The catalog names another key than the pinned one: nothing is installed from it until the admin confirms it
 */
export type KeyChange = { state: 'ADDED' | 'CHANGED' | 'REMOVED'; fingerprint: string | null };

/**
 * Repository with its offers or its error
 */
export type RepositoryView = {
    url: string;
    name: string | null;
    /**
     * The pinned key, null for a repository without a key
     */
    fingerprint: string | null;
    keyChange: KeyChange | null;
    error: string | null;
    plugins: RepositoryOffer[];
};

/**
 * A catalog read before adding it, for the admin to confirm its key
 */
export type RepositoryPreview = { url: string; name: string | null; fingerprint: string | null; plugins: number };

/**
 * A key fingerprint in groups of four characters, easier to compare by eye
 * @param fingerprint: string
 * @return string
 */
export function groupedFingerprint(fingerprint: string): string {
    return fingerprint.match(/.{1,4}/g)?.join(' ') ?? fingerprint;
}

export const kindLabel: Record<PluginKind, string> = {
    server: 'Server',
    client: 'Client',
    'client-server': 'Client + Server'
};

/**
 * A record needs the admin's confirmation before the next start loads it
 * @param r: LaunchRecord
 * @return boolean
 */
export function needsConfirmation(r: LaunchRecord): boolean {
    return r.signature !== 'SIGNED_TRUSTED' && r.acceptedSha256 !== r.sha256;
}

/**
 * The message of a failed request, the message field of a JSON error, else the text
 * @param error: unknown
 * @return string
 */
export function message(error: unknown): string {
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

/**
 * State and actions of the plugin page
 * @return object plugin manager
 */
export function createPluginManager() {
    let plugins = $state<PluginItem[]>([]);
    let launch = $state<{ directory: string; startError: string; state: LaunchState } | null>(null);
    let staged = $state<StagedJar[]>([]);
    let repositories = $state<RepositoryView[]>([]);
    let repositoriesLoaded = $state(false);
    let loading = $state(false);

    /**
     * Loads the repositories, an error becomes an entry
     */
    async function fetchRepositoriesInner() {
        try {
            const o = await apiFetch<{ repositories: RepositoryView[] }>('/admin/plugins/repositories');
            repositories = o.repositories;
        } catch (e) {
            repositories = [{ url: '', name: null, fingerprint: null, keyChange: null, error: message(e), plugins: [] }];
        }
    }

    /**
     * Loads plugins, launch state and staged jars
     */
    async function refresh() {
        loading = true;
        try {
            const [p, l, s] = await Promise.all([
                apiFetch<PluginItem[]>('/admin/plugins'),
                apiFetch<{ directory: string; startError: string; state: LaunchState }>('/admin/plugins/launch'),
                apiFetch<StagedJar[]>('/admin/plugins/staging')
            ]);
            plugins = p;
            launch = l;
            staged = s;
        } finally {
            loading = false;
        }
    }

    /**
     * Runs an action and reloads the page data
     * @param action: () => Promise<unknown> API call
     * @return Promise<{ success: boolean, error?: string }> result
     */
    async function run(action: () => Promise<unknown>): Promise<{ success: boolean; error?: string }> {
        try {
            await action();
            await refresh();
            if (repositoriesLoaded) await fetchRepositoriesInner();
            return { success: true };
        } catch (e) {
            return { success: false, error: message(e) };
        }
    }

    return {
        get plugins() { return plugins; },
        get launch() { return launch; },
        get staged() { return staged; },
        get repositories() { return repositories; },
        get repositoriesLoaded() { return repositoriesLoaded; },
        /**
         * The offer of the plugin's own repository, for its update button
         * @param p: PluginItem
         * @return RepositoryOffer | undefined
         */
        offerFromOrigin(p: PluginItem): RepositoryOffer | undefined {
            if (!p.origin) return undefined;
            return repositories.find((r) => r.url === p.origin!.repository)?.plugins.find((o) => o.id === p.id);
        },
        get loading() { return loading; },
        refresh,

        setEnabled: (id: string, value: boolean) =>
            run(() => apiFetch(`/admin/plugins/${id}/enabled?value=${value}`, { method: 'POST' })),
        deleteData: (id: string) =>
            run(() => apiFetch(`/admin/plugins/${id}/delete-data`, { method: 'POST' })),
        uninstall: (id: string, value: boolean) =>
            run(() => apiFetch(`/admin/plugins/${id}/uninstall?value=${value}`, { method: 'POST' })),
        removeStaged: (fileName: string) =>
            run(() => apiFetch(`/admin/plugins/staging/${encodeURIComponent(fileName)}`, { method: 'DELETE' })),
        accept: (id: string, value: boolean) =>
            run(() => apiFetch(`/admin/plugins/launch/${id}/accept?value=${value}`, { method: 'POST' })),
        saveSetting: (key: string, value: string) =>
            run(() => apiFetch(`/settings/set?${new URLSearchParams({ key, value })}`, { method: 'POST' })),

        async upload(jar: File, signature: File | null, onProgress: (share: number) => void) {
            const form = new FormData();
            form.append('file', jar);
            if (signature) form.append('signature', signature);
            return run(() => apiUpload('/admin/plugins/upload', form, onProgress));
        },

        /**
         * What the next start would decide, nothing is moved or loaded
         */
        async check(): Promise<{ state?: LaunchState; error?: string }> {
            try {
                return { state: await apiFetch<LaunchState>('/admin/plugins/launch/check', { method: 'POST' }) };
            } catch (e) {
                return { error: message(e) };
            }
        },

        async fetchRepositories() {
            try {
                const o = await apiFetch<{ repositories: RepositoryView[] }>('/admin/plugins/repositories');
                repositories = o.repositories;
            } catch (e) {
                repositories = [{ url: '', name: null, fingerprint: null, keyChange: null, error: message(e), plugins: [] }];
            }
            repositoriesLoaded = true;
        },

        /**
         * Reads a catalog before adding it, its name and key, for the admin to confirm
         */
        async previewRepository(url: string): Promise<{ preview?: RepositoryPreview; error?: string }> {
            try {
                return { preview: await apiFetch<RepositoryPreview>(`/admin/plugins/repositories/preview?${new URLSearchParams({ url })}`) };
            } catch (e) {
                return { error: message(e) };
            }
        },
        /**
         * Adds a repository and pins the key the admin confirmed
         */
        addRepository: (url: string, fingerprint: string | null) =>
            run(async () => {
                await apiFetch('/admin/plugins/repositories', { method: 'POST', body: JSON.stringify({ url, fingerprint }) });
            }),
        /**
         * Trusts the key a catalog names now, the old one is no longer trusted
         */
        confirmRepositoryKey: (url: string, fingerprint: string | null) =>
            run(async () => {
                await apiFetch('/admin/plugins/repositories/key', { method: 'POST', body: JSON.stringify({ url, fingerprint }) });
            }),
        removeRepository: (url: string) =>
            run(() => apiFetch(`/admin/plugins/repositories?${new URLSearchParams({ url })}`, { method: 'DELETE' })),
        setAutoUpdate: (id: string, value: boolean) =>
            run(() => apiFetch(`/admin/plugins/${id}/auto-update?value=${value}`, { method: 'POST' })),

        installFromRepository: (repository: string, id: string, version: string | null) =>
            run(() => apiFetch(`/admin/plugins/repositories/install?${new URLSearchParams(
                version ? { repository, id, version } : { repository, id })}`, { method: 'POST' })),
    };
}
