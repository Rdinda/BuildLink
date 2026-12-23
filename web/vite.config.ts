import { defineConfig } from 'vite';

export default defineConfig({
  build: { chunkSizeWarningLimit: 800 },
  server: {
    proxy: {
      // Em desenvolvimento a página vem do Vite e os dados, do jogo aberto.
      '/api': {
        target: 'http://127.0.0.1:25580',
        configure: (proxy) => proxy.on('proxyReq', (request) => request.removeHeader('origin')),
      },
    },
  },
});
