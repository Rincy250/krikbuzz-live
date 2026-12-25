import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

// In development, the Spring Boot backend runs on 8080. In production the backend
// serves this app itself, so every address is on the same site.
export default defineConfig({
  plugins: [react()],
  server: {
    proxy: {
      '/api': 'http://localhost:8080',
      '/ws': { target: 'ws://localhost:8080', ws: true },
    },
  },
});
