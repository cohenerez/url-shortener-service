import react from '@vitejs/plugin-react';
import { defineConfig } from 'vite';

export default defineConfig({
  // The gateway serves the site under /app, because short links use the root.
  base: '/app/',
  plugins: [react()],
  server: { proxy: { '/api': 'http://localhost:8090' } },
});
