import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import { imagetools } from 'vite-imagetools'
import { skillAssets } from './skillAssets.js'

const backend = 'http://127.0.0.1:8090'
// Keep the browser's Host header so Spring can detect the alternate loopback hostname.
const oauthProxy = { target: backend, changeOrigin: false }

const server = {
  host: '127.0.0.1',
  port: 5173,
  strictPort: true,
  proxy: {
    '/api': backend,
    '/oauth2': oauthProxy,
    '/login/oauth2': oauthProxy,
    '/ws/chat': { target: backend, ws: true, changeOrigin: false },
  },
}
export default defineConfig({ plugins: [react(), imagetools(), skillAssets()], server, preview: server })
