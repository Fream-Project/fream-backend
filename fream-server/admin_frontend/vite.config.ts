import tailwindcss from '@tailwindcss/vite';
import adapter from '@sveltejs/adapter-static';
import {sveltekit} from '@sveltejs/kit/vite';
import {defineConfig, loadEnv} from 'vite';

export default defineConfig(({ mode }) => {
	const apiBase = loadEnv(mode, process.cwd(), 'VITE_').VITE_API_BASE_URL;
	return {
		plugins: [
			tailwindcss(),
			sveltekit({
				compilerOptions: {
					// Force runes mode for the project, except for libraries, can be removed in svelte 6
					runes: ({ filename }) =>
						filename.split(/[/\\]/).includes('node_modules') ? undefined : true
				},
				adapter: adapter({
					fallback: 'index.html',
					strict: false
				})
			})
		],
		// In production the server serves the panel, so plugin pages, iframes share its origin and call its API
		// The dev server forwards /api to the server, so plugin pages keep that same origin, postMessage login
		server: apiBase ? { proxy: { '/api': { target: apiBase, changeOrigin: true } } } : undefined
	};
});
