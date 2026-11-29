import { defineConfig, loadEnv } from 'vite';
import react from '@vitejs/plugin-react';

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), 'NEXUS_');
  const target = env.NEXUS_API_TARGET || 'http://127.0.0.1:9080';
  return {
    plugins: [react()],
    server: {
      host: '127.0.0.1',
      port: 5173,
      strictPort: true,
      proxy: {
        '/api': { target, changeOrigin: false },
        '/actuator': { target, changeOrigin: false },
      },
    },
    build: { outDir: 'dist', sourcemap: false },
  };
});
