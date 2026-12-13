import {can, clearMyPermissions, loadMyPermissions} from './permissions.svelte';
import {goto} from '$app/navigation';
import {apiFetch, pollSsoClientLogin} from './api';
import {serverRestart} from './serverRestart.svelte';

/**
 * Public SSO Provider representation for the login screen
 */
export type SsoProviderPublic = {
    id: string;
    name: string;
    bannerMediaId: string | null;
};

/**
 * Builds the public URL for streaming an SSO provider banner image
 * @param bannerMediaId: string UUID of the banner media
 * @return string Full URL to the public banner endpoint
 */
export function getSsoBannerUrl(bannerMediaId: string): string {
    const base = (import.meta.env?.VITE_API_BASE_URL || '').replace(/\/$/, '');
    const apiPrefix = base.endsWith('/api') ? base : `${base}/api`;
    return `${apiPrefix}/sso/banner/${bannerMediaId}`;
}

/**
 * Creates an authentication manager to handle user authentication state and actions
 * @return object containing authentication state and methods for login, SSO login, logout and checking authentication
 */
export function createAuthManager() {
    let isAuthenticated = $state(false);
    let isChecking = $state(true);
    let hasCheckedOnce = $state(false);
    let ssoProviders = $state<SsoProviderPublic[]>([]);

    /**
     * Helper-Method: Clear session
     */
    function clearSession() {
        localStorage.removeItem('token');
        localStorage.removeItem('expiresAt');
        isAuthenticated = false;
        clearMyPermissions();
    }

    /**
     * Helper-Method: Checks if the token stored in localStorage is still valid based on its expiration time
     * @return boolean True if the token is valid, false otherwise
     */
    function isTokenLocallyValid(): boolean {
        const token = localStorage.getItem('token');
        const expiresAt = localStorage.getItem('expiresAt');

        if (!token || !expiresAt) return false;
        return Date.now() < parseInt(expiresAt, 10);
    }

    /**
     * Helper-Method: Validates the token with the server
     * @return Promise<boolean> True if the token is valid, false otherwise
     */
    async function validateTokenWithServer(): Promise<boolean> {
        try {
            await apiFetch('/auth/validate');
            return true;
        } catch {
            return false;
        }
    }

    /**
     * Helper-Method: Stores token, verifies admin role and navigates to dashboard
     * @param token: string
     * @param expiresAt: number
     * @return Promise<{ success: boolean; error?: string }>
     */
    async function finalizeTokenLogin(token: string, expiresAt?: number): Promise<{ success: boolean; error?: string }> {
        localStorage.setItem('token', token);

        const effectiveExpiresAt = expiresAt ?? (Date.now() + 24 * 60 * 60 * 1000);
        localStorage.setItem('expiresAt', effectiveExpiresAt.toString());

        await loadMyPermissions();

        if (can('admin.panel')) {
            isAuthenticated = true;
            await goto('/');
            return { success: true };
        } else {
            clearSession();
            return { success: false, error: 'This account may not open the admin panel (permission admin.panel)' };
        }
    }

    /**
     * Logs in the user with the provided credentials
     * @param username: string username of the user
     * @param password: string password of the user
     * @return Promise<{ success: boolean, error?: string }> promise resolving to an object indicating the success or failure of the login attempt
     */
    async function login(username: string, password: string): Promise<{ success: boolean; error?: string }> {
        try {
            // Attempt to log in and retrieve the token and its expiration time
            const response = await apiFetch<{ token: string; expiresAt?: number }>('/auth/login', {
                method: 'POST',
                body: JSON.stringify({ username, password })
            });

            // Handle response
            if (response?.token) {
                return await finalizeTokenLogin(response.token, response.expiresAt);
            }

            return { success: false, error: 'No token received' };
        } catch (e: any) {
            return { success: false, error: e.message || 'Login failed' };
        }
    }

    /**
     * Loads all enabled SSO providers for the login page
     */
    async function fetchPublicSsoProviders() {
        try {
            const providers = await apiFetch<SsoProviderPublic[]>('/sso/providers/public');
            ssoProviders = providers || [];
        } catch (e) {
            console.error('Failed to load public SSO providers:', e);
            ssoProviders = [];
        }
    }

    /**
     * Helper to generate a random UUID safely across all environments, browser/Node
     * @return string
     */
    function generateUUID(): string {
        if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
            return crypto.randomUUID();
        }
        // Fallback for secure random hex UUID generation
        return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (c) => {
            const r = (Math.random() * 16) | 0;
            const v = c === 'x' ? r : (r & 0x3) | 0x8;
            return v.toString(16);
        });
    }

    /**
     * Initiates the OpenID Connect login via Popup and polls for completion
     * @param providerId: string
     * @return Promise<{ success: boolean; error?: string }>
     */
    async function startSsoLogin(providerId: string): Promise<{ success: boolean; error?: string }> {
        try {
            const redirectUri = `${window.location.origin}/api/sso/client-callback`;
            const rawState = `${providerId}:${generateUUID()}`;

            const params = new URLSearchParams({
                redirectUri,
                state: rawState
            });

            const response = await apiFetch<{ authorizationUrl: string; state: string }>(
                `/sso/authorize/${providerId}?${params.toString()}`
            );

            if (!response?.authorizationUrl) {
                return { success: false, error: 'Failed to retrieve SSO authorization URL' };
            }

            const popup = window.open(response.authorizationUrl, 'SSO_Login', 'width=520,height=680,left=200,top=200');

            return new Promise((resolve) => {
                let attempts = 0;
                const pollTimer = setInterval(async () => {
                    attempts++;

                    if (popup && popup.closed) {
                        clearInterval(pollTimer);
                        resolve({ success: false, error: 'Login window was closed' });
                        return;
                    }

                    if (attempts > 120) {
                        clearInterval(pollTimer);
                        resolve({ success: false, error: 'SSO login timed out' });
                        return;
                    }

                    try {
                        const pollRes = await pollSsoClientLogin(response.state);
                        if (pollRes.status === 'success' && pollRes.token) {
                            clearInterval(pollTimer);
                            if (popup) popup.close();

                            const finalRes = await finalizeTokenLogin(pollRes.token, pollRes.expiresAt);
                            resolve(finalRes);
                        } else if (pollRes.status === 'error') {
                            clearInterval(pollTimer);
                            if (popup) popup.close();
                            resolve({ success: false, error: pollRes.error || 'SSO authentication failed' });
                        }
                    } catch {
                    }
                }, 1500);
            });
        } catch (e: any) {
            return { success: false, error: e.message || 'Failed to start SSO login' };
        }
    }

    /**
     * Checks the current authentication status
     * @param currentPath: string current path of the application
     */
    async function checkAuth(currentPath: string) {
        // The server restarts: it does not answer for a while, which says nothing about the login
        if (serverRestart.active) return;
        if (!hasCheckedOnce) {
            isChecking = true;
        }

        const isLoginPage = currentPath === '/login';
        const locallyValid = isTokenLocallyValid();

        if (!locallyValid) {
            clearSession();
            if (!isLoginPage) await goto('/login');
            isChecking = false;
            hasCheckedOnce = true;
            return;
        }

        const serverValid = await validateTokenWithServer();
        if (!serverValid) {
            clearSession();
            if (!isLoginPage) await goto('/login');
        } else {
            // Rights can change at any time, roles, lock: reloaded with every check
            try {
                await loadMyPermissions();
            } catch {
                clearSession();
                if (!isLoginPage) await goto('/login');
                isChecking = false;
                hasCheckedOnce = true;
                return;
            }
            if (!can('admin.panel')) {
                clearSession();
                if (!isLoginPage) await goto('/login');
            } else {
                isAuthenticated = true;
                if (isLoginPage) await goto('/');
            }
        }

        isChecking = false;
        hasCheckedOnce = true;
    }

    /**
     * Logs out the current user
     */
    function logout() {
        clearSession();
        goto('/login');
    }

    return {
        get isAuthenticated() { return isAuthenticated; },
        get isChecking() { return isChecking; },
        get hasCheckedOnce() { return hasCheckedOnce; },
        get ssoProviders() { return ssoProviders; },

        login,
        fetchPublicSsoProviders,
        startSsoLogin,
        checkAuth,
        logout
    };
}