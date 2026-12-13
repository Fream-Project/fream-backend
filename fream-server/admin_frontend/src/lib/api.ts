const BASE_URL = import.meta.env?.VITE_API_BASE_URL || '';

/**
 * Get headers for the API request, including Authorization and Content-Type
 * @param body: RequestInit['body'] Body of the request, used to determine if Content-Type should be set to application/json
 */
function getHeaders(body?: RequestInit['body']): Record<string, string> {
    const headers: Record<string, string> = {};
    const token = localStorage.getItem('token');

    if (token) {
        headers['Authorization'] = `Bearer ${token}`;
    }

    if (!(body instanceof FormData)) {
        headers['Content-Type'] = 'application/json';
    }

    return headers;
}

/**
 * Fetch data from the API with proper headers and error handling
 * @param endpoint: string API endpoint to fetch data from
 * @param options: RequestInit Fetch options, including method, headers, body
 * @return Promise<T> Parsed JSON response or text response based on content type
 */
export async function apiFetch<T>(endpoint: string, options: RequestInit = {}): Promise<T> {
    const formattedEndpoint = endpoint.startsWith('/') ? endpoint : `/${endpoint}`;

    // Check if the endpoint starts with any of the specified prefixes, if not, use '/gm'
    const fullPath = (
        formattedEndpoint.startsWith('/gm') ||
        formattedEndpoint.startsWith('/settings') ||
        formattedEndpoint.startsWith('/user') ||
        formattedEndpoint.startsWith('/auth') ||
        formattedEndpoint.startsWith('/media') ||
        formattedEndpoint.startsWith('/sso') ||
        formattedEndpoint.startsWith('/admin') ||
        formattedEndpoint.startsWith('/info')
    )
        ? `/api${formattedEndpoint}`
        : `/api/gm${formattedEndpoint}`;

    // Calc URL
    const cleanBase = BASE_URL.endsWith('/') ? BASE_URL.slice(0, -1) : BASE_URL;
    const url = `${cleanBase}${fullPath}`;

    // Fetch with headers and options
    const response = await fetch(url, {
        ...options,
        headers: {
            ...getHeaders(options.body),
            ...options.headers
        }
    });

    // Error handling
    if (!response.ok) {
        const errText = await response.text().catch(() => '');
        throw new Error(`API Error: ${response.status} ${response.statusText} - ${errText}`);
    }

    if (response.status === 204) {
        return null as T;
    }

    // Determine content type and parse accordingly
    const contentType = response.headers.get("content-type");
    if (contentType && contentType.includes("application/json")) {
        return await response.json();
    } else {
        const text = await response.text();
        return text as unknown as T;
    }
}

/**
 * Uploads a form, with files to the API and reports the upload progress, 0..1. XMLHttpRequest instead of fetch:
 * fetch reports no upload progress, and runtime files can be hundreds of MB
 * @param endpoint: string API endpoint below /api, e.g. '/gm/runtimes/upload'
 * @param form: FormData Form data to send
 * @param onProgress: (share: number) => void Called with the share uploaded so far
 * @return Promise<T> Parsed JSON response
 */
export function apiUpload<T>(endpoint: string, form: FormData, onProgress: (share: number) => void): Promise<T> {
    const cleanBase = BASE_URL.endsWith('/') ? BASE_URL.slice(0, -1) : BASE_URL;
    const path = endpoint.startsWith('/') ? endpoint : `/${endpoint}`;
    return new Promise((resolve, reject) => {
        const xhr = new XMLHttpRequest();
        xhr.open('POST', `${cleanBase}/api${path}`);
        const token = localStorage.getItem('token');
        if (token) xhr.setRequestHeader('Authorization', `Bearer ${token}`);
        xhr.upload.onprogress = (e) => {
            if (e.lengthComputable && e.total > 0) onProgress(e.loaded / e.total);
        };
        xhr.onload = () => {
            if (xhr.status >= 200 && xhr.status < 300) {
                try {
                    resolve(JSON.parse(xhr.responseText) as T);
                } catch {
                    resolve(xhr.responseText as unknown as T);
                }
            } else {
                reject(new Error(`API Error: ${xhr.status} ${xhr.statusText} - ${xhr.responseText}`));
            }
        };
        xhr.onerror = () => reject(new Error('Network error during upload.'));
        xhr.send(form);
    });
}

/**
 * Polls the Fream backend to check if the external browser SSO login has completed
 * @param state: string
 * @return Promise<object>
 */
export async function pollSsoClientLogin(state: string): Promise<{ status: 'pending' | 'success' | 'error'; error?: string; token?: string; expiresAt?: number }> {
    const params = new URLSearchParams({ state });
    return await apiFetch<{ status: 'pending' | 'success' | 'error'; error?: string; token?: string; expiresAt?: number }>(
        `/sso/client-poll?${params.toString()}`,
        { method: 'GET' }
    );
}