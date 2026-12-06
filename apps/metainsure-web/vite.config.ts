import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

// 开发服务器代理 API 与 Swagger，页面在本地和 Nginx 下均使用同源相对路径。
const proxy = Object.fromEntries(
  ['/api', '/v3/api-docs', '/swagger-ui'].map(prefix => [
    prefix,
    { target: process.env.API_PROXY_TARGET || 'http://127.0.0.1:8080' },
  ]),
)

export default defineConfig({
  plugins: [react()],
  server: { proxy },
  preview: { proxy },
})
