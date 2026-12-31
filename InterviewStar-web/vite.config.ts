import { fileURLToPath, URL } from 'node:url'
import { defineConfig } from 'vitest/config'
import vue from '@vitejs/plugin-vue'
import tailwindcss from '@tailwindcss/vite'

const devProxy = {
  '/api': {
    target: 'http://localhost:9090',
    changeOrigin: true,
    headers: {
      Origin: 'http://localhost:5173',
    },
  },
  '/ws': {
    target: 'ws://localhost:9090',
    ws: true,
    changeOrigin: true,
    rewriteWsOrigin: true,
    headers: {
      Origin: 'http://localhost:5173',
    },
  },
}

export default defineConfig({
  plugins: [vue(), tailwindcss()],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  server: {
    host: '0.0.0.0',
    port: 5173,
    proxy: devProxy,
  },
  preview: {
    host: '0.0.0.0',
    port: 4173,
    proxy: devProxy,
  },
  build: {
    // @thegw/liquidglass-vue 单包内置 WebGL2 光学着色器与物理引擎（约 880 kB）
    chunkSizeWarningLimit: 950,
    rollupOptions: {
      output: {
        manualChunks(id) {
          if (!id.includes('node_modules')) return undefined
          if (id.includes('@thegw/liquidglass-vue') || id.includes('@ui-sdk/')) {
            return 'liquidglass'
          }
          if (
            id.includes('markdown-it') ||
            id.includes('highlight.js') ||
            id.includes('dompurify')
          ) {
            return 'markdown-vendor'
          }
          if (id.includes('lucide-vue-next')) {
            return 'icons-vendor'
          }
          if (
            id.includes('/vue/') ||
            id.includes('/@vue/') ||
            id.includes('vue-router') ||
            id.includes('pinia')
          ) {
            return 'vue-vendor'
          }
          return undefined
        },
      },
    },
  },
  test: {
    environment: 'jsdom',
    globals: true,
    setupFiles: './src/test/setup.ts',
  },
})
