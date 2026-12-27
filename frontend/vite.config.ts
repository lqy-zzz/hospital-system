import { defineConfig, loadEnv } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'

export default defineConfig(({ mode }) => ({
  plugins: [react(), tailwindcss()],
  server: { proxy: { '/api': loadEnv(mode, '.', 'HIS_').HIS_BACKEND || 'http://127.0.0.1:8080' } },
  build: {
    rollupOptions: {
      output: {
        manualChunks(id) {
          if (id.includes('zrender')) return 'zrender'
          if (id.includes('echarts')) return 'echarts'
        },
      },
    },
  },
}))
