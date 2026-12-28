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
          // 图表核心和渲染器共享运行时代码，拆开可能导致循环初始化和首屏白屏。
          if (/\/node_modules\/(echarts|zrender)\//.test(id)) return 'echarts'
        },
      },
    },
  },
}))
