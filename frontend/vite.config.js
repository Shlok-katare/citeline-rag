import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    proxy: {
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true,
        configure: (proxy) => {
          proxy.on('error', (_err, _req, res) => {
            if (!res.headersSent) {
              res.writeHead(503, { 'Content-Type': 'application/json' });
            }
            res.end(
              JSON.stringify({
                status: 503,
                error: 'Service Unavailable',
                message:
                  'Backend API (http://localhost:8080) is offline. Start Spring Boot to connect.',
              })
            );
          });
        },
      },
    },
  },
});
