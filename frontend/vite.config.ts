import { defineConfig, loadEnv } from 'vite';
import react from '@vitejs/plugin-react';

export default defineConfig(({ mode }) => {
  const target = loadEnv(mode, '.', 'API_').API_PROXY_TARGET || 'http://localhost:8080';
  return {
    plugins: [react()],
    server: {
      port: 5173,
      strictPort: true,
      allowedHosts: ['.ngrok-free.dev', '.ngrok-free.app', '.trycloudflare.com', 'localhost'],
      proxy: {
        '/api': target,
        '/files': target,
      },
    },
  };
});

