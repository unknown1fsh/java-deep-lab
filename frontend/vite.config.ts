/// <reference types="vitest/config" />
import { fileURLToPath, URL } from 'node:url'
import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'
import { visualizer } from 'rollup-plugin-visualizer'

const backend = process.env.VITE_BACKEND_URL ?? 'http://localhost:8080'

export default defineConfig({
  plugins: [
    react(),
    tailwindcss(),
    process.env.ANALYZE_BUNDLE === '1' && visualizer({ filename: 'dist/bundle-report.html', gzipSize: true, brotliSize: true }),
  ],
  resolve: {
    alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) },
  },
  server: {
    host: '127.0.0.1',
    port: 5173,
    strictPort: true,
    // Same-origin in development: the browser talks to Vite, Vite forwards /api to Spring Boot.
    // ws: the lab control channel (/api/v1/lab-control, TE-05) is a WebSocket upgrade on the same prefix.
    proxy: { '/api': { target: backend, changeOrigin: false, ws: true } },
  },
  preview: { host: '127.0.0.1', port: 4173 },
  build: {
    manifest: true,
    chunkSizeWarningLimit: 4000,
  },
  test: {
    environment: 'jsdom',
    setupFiles: ['./src/test/setup.ts'],
    include: ['src/**/*.test.{ts,tsx}'],
    css: false,
  },
})
