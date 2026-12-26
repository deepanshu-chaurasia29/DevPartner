import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

// Preserve the browser origin for Spring's OAuth redirect and session cookie.
const server = {
  host: '127.0.0.1',
  port: 5173,
  strictPort: true,
  proxy: {
    '/api': 'http://127.0.0.1:8090',
    '/oauth2': 'http://127.0.0.1:8090',
    '/login/oauth2': 'http://127.0.0.1:8090',
  },
}
export default defineConfig({ plugins: [react()], server, preview: server })
