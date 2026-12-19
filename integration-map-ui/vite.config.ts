import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import tailwindcss from '@tailwindcss/vite';

// `npm run dev` proxies /api to the server (MAP_SERVER, default http://localhost:8090).
// `npm run dev:mock` serves a built-in demo dataset instead (VITE_MOCK=1 from .env.mock).
const target = (globalThis as { process?: { env?: Record<string, string | undefined> } }).process?.env?.MAP_SERVER
  ?? 'http://localhost:8090';

export default defineConfig({
  base: '/',
  plugins: [react(), tailwindcss()],
  server: {
    port: 5173,
    proxy: {
      '/api': { target, changeOrigin: true },
    },
  },
  build: {
    outDir: 'dist',
    sourcemap: false,
    chunkSizeWarningLimit: 2000,
  },
});
