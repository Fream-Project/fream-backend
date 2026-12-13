import {apiFetch} from './api';
import {message} from './plugins.svelte';

/**
 * Longest wait for the server to come back before the page reloads anyway
 */
const WAIT_MS = 60_000;

let active = $state(false);

/**
 * A restart of the server runs: the page waits for it, the login check pauses meanwhile
 */
export const serverRestart = {
    get active() {
        return active;
    }
};

/**
 * Restarts the server, waits until it went down and answers again, at most a minute and reloads the page
 * @return Promise<string | null> error when the server refused the restart, the page stays, else nothing, the page reloads
 */
export async function restartServer(): Promise<string | null> {
    active = true;
    try {
        await apiFetch('/admin/system/restart', {method: 'POST'});
    } catch (e) {
        active = false;
        return message(e);
    }
    const end = Date.now() + WAIT_MS;
    let down = false;
    while (Date.now() < end) {
        await new Promise((r) => setTimeout(r, 1000));
        try {
            await apiFetch('/info');
            if (down) break;
        } catch {
            down = true;
        }
    }
    location.reload();
    return null;
}
