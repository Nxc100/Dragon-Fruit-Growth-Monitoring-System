import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig(({ mode }) => {
  const local = loadEnv(mode, process.cwd(), 'DFG_')
  const target = process.env.DFG_FRONTEND_API || local.DFG_FRONTEND_API || 'http://127.0.0.1:8080'
  return {
    plugins: [vue()],
    server: { proxy: { '/api': { target } } },
    preview: { proxy: { '/api': { target } } },
  }
})
