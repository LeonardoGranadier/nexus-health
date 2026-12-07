import { defineConfig, loadEnv } from 'vite'
import react from '@vitejs/plugin-react'

export default defineConfig(({mode}) => {
  const env = loadEnv(mode, process.cwd(), '')
  const target = env.NEXUS_API_TARGET || 'http://localhost:8080'
  return { plugins: [react()], server: { host: '127.0.0.1', proxy: { '/api': { target, changeOrigin: true } } },
    preview: { host: '127.0.0.1', proxy: { '/api': { target, changeOrigin: true } } } }
})
