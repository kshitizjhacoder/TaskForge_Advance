/// <reference types="vitest/config" />
import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import path from 'node:path'
import { defineConfig } from 'vite'

/**
 * Vite configuration for the TaskForge frontend.
 *
 * - `@/` is an alias for `src/`, so imports don't need long relative paths.
 * - In development, `/api` calls are proxied to the Spring Boot backend, so the browser sees
 *   one origin and no CORS setup is needed locally.
 * - The `test` block configures Vitest (unit and component tests in a simulated browser).
 */
export default defineConfig({
  plugins: [react(), tailwindcss()],
  resolve: {
    alias: { '@': path.resolve(import.meta.dirname, './src') },
  },
  server: {
    port: 5173,
    proxy: {
      '/api': { target: process.env.VITE_PROXY_TARGET ?? 'http://localhost:8080', changeOrigin: true },
    },
  },
  test: {
    environment: 'jsdom',
    setupFiles: ['./src/test/setup.ts'],
    include: ['src/**/*.test.{ts,tsx}'],
    css: false,
  },
})
