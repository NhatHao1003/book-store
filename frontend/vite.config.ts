import { loadEnv } from 'vite';
import { defineConfig } from 'vitest/config';
import react from '@vitejs/plugin-react';
export default defineConfig(({ mode }) => {
  const target = loadEnv(mode, '.', 'API_').API_PROXY_TARGET || 'http://localhost:8082';
  return {
    plugins: [react()],
    test: {
      setupFiles: ['./src/test/setup.ts'],
    },
    server: {
      proxy: {
        '/api': target,
        '/files': target,
      },
    },
  };
});
