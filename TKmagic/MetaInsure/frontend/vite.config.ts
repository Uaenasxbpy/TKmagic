import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import { fileURLToPath } from 'node:url'

// 开发服务器代理 API 与 Swagger，页面在本地和 Nginx 下都使用相同的相对路径。
const proxy = Object.fromEntries(['/api', '/v3/api-docs', '/swagger-ui'].map(prefix => [
  prefix, { target: process.env.API_PROXY_TARGET || 'http://127.0.0.1:8080' },
]))

export default defineConfig({
  plugins: [react()],
  server: {
    // 直接读取验收脚本使用的两份样本，避免前后端各维护一份配置。
    fs: { allow: [fileURLToPath(new URL('.', import.meta.url)), fileURLToPath(new URL('../scripts/samples', import.meta.url))] },
    proxy,
  },
  preview: { proxy },
})
