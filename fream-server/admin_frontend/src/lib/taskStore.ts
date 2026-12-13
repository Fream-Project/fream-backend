import {writable} from 'svelte/store';
import {apiFetch} from './api';

export const activeTasks = writable<Record<string, string>>({});
/**
 * Pages of the admin panel that running tasks open, task name to path, e.g. a plugin page
 */
export const taskLinks = writable<Record<string, string>>({});

const listeningChannels = new Set<string>();
const finishedChannels = new Set<string>();

type TaskCompleteCallback = (taskName: string) => void;
const taskCompleteCallbacks = new Set<TaskCompleteCallback>();

/**
 * Registers a callback function to be invoked when a task is completed
 * @param callback: TaskCompleteCallback callback function to register
 */
export function onTaskComplete(callback: TaskCompleteCallback) {
    taskCompleteCallbacks.add(callback);
    return () => {
        taskCompleteCallbacks.delete(callback);
    };
}

/**
 * Fetches the list of currently running tasks from the server and updates the activeTasks store
 */
export async function updateTasks() {

    // Prevent updates on the login page
    if (window.location.pathname === '/login') {
        return;
    }

    try {
        // Fetch the list of currently running emitters from the server
        const runningNames = await apiFetch<string[]>(`/gm/emitters?t=${Date.now()}`, {
            cache: 'no-store'
        });

        if (!runningNames) return;

        const links = await apiFetch<Record<string, string>>(`/gm/tasks/links?t=${Date.now()}`, {
            cache: 'no-store'
        }).catch(() => null);
        // Only paths inside the admin panel, the server checks this too
        taskLinks.set(Object.fromEntries(Object.entries(links ?? {})
            .filter(([, link]) => typeof link === 'string' && link.startsWith('/') && !link.startsWith('//'))));

        // update task store to remove finished tasks and add new ones
        activeTasks.update(current => {
            const updated = { ...current };
            for (const name of Object.keys(updated)) {
                if (!runningNames.includes(name) && !finishedChannels.has(name)) {
                    delete updated[name];
                    listeningChannels.delete(name);
                }
            }
            return updated;
        });

        for (const name of runningNames) {
            if (!listeningChannels.has(name)) {
                connectToTaskStream(name);
            }
        }
    } catch (e) {
        console.error("Failed to fetch running emitters:", e);
    }
}

/**
 * Connects to the task stream for a specific task name, listens for updates
 * @param name: string
 */
export async function connectToTaskStream(name: string) {
    if (listeningChannels.has(name)) return;

    listeningChannels.add(name);
    activeTasks.update(current => ({ ...current, [name]: 'Connecting...' }));

    const token = localStorage.getItem('token');
    const baseUrl = import.meta.env?.VITE_API_BASE_URL || '';
    const cleanBase = baseUrl.endsWith('/') ? baseUrl.slice(0, -1) : baseUrl;

    try {
        // raw fetch to get the stream
        const url = `${cleanBase}/api/gm/tasks/status?name=${encodeURIComponent(name)}`;
        const response = await fetch(url, {
            headers: {
                Accept: 'text/event-stream',
                ...(token ? { Authorization: `Bearer ${token}` } : {})
            },
            cache: 'no-store'
        });

        // e.g. 401, or a 502 from a reverse proxy: no stream, the next updateTasks() poll tries again
        if (!response.ok || !response.body) {
            console.error(`Stream-Connection-Error for ${name}: HTTP ${response.status}`);
            listeningChannels.delete(name);
            return;
        }

        // Read the stream in the background
        (async () => {
            const reader = response.body!.getReader();
            const decoder = new TextDecoder('utf-8');
            // A chunk can end in the middle of a line, often behind a proxy: keep the rest for the next chunk
            let buffered = '';
            let currentEvent = '';
            let completed = false;

            while (!completed) {
                const { value, done } = await reader.read();
                if (done) break;

                buffered += decoder.decode(value, { stream: true });
                const lines = buffered.split(/\r?\n/);
                buffered = lines.pop() ?? '';

                for (const line of lines) {
                    if (line === '') {
                        // Blank line = end of an event
                        currentEvent = '';
                    } else if (line.startsWith('event:')) {
                        currentEvent = line.slice('event:'.length).trim();
                    } else if (line.startsWith('data:')) {
                        const data = line.slice('data:'.length).trim();

                        if (currentEvent === 'init' || currentEvent === 'update' || currentEvent === 'complete') {
                            activeTasks.update(current => ({ ...current, [name]: data }));
                        }

                        if (currentEvent === 'complete') {
                            completed = true;
                            finishedChannels.add(name);
                            taskCompleteCallbacks.forEach(cb => cb(name));
                            reader.cancel().catch(() => {});

                            // delete after 3 seconds delay from store
                            setTimeout(() => {
                                activeTasks.update(current => {
                                    const updated = { ...current };
                                    delete updated[name];
                                    return updated;
                                });
                                listeningChannels.delete(name);
                                finishedChannels.delete(name);
                            }, 3000);
                            break;
                        }
                    }
                    // Lines starting with ':' are keep-alive comments, "ping".
                }
            }

            // The stream ended without "complete", proxy timeout, server restart: let the next poll reconnect
            // if the task is still running
            if (!completed) listeningChannels.delete(name);
        })().catch(err => {
            // Error handling: stream reading process
            console.error(`Background-Stream-Error ${name}:`, err);
            listeningChannels.delete(name);
            finishedChannels.delete(name);
        });

    } catch (err) {
        // Error handling: initial fetch or connection error
        console.error(`Stream-Connection-Error for ${name}:`, err);
        listeningChannels.delete(name);
    }
}