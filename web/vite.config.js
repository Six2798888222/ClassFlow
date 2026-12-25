import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

// 构建产物直接输出到 Android 工程的 assets/www，供内置 WebView 加载
export default defineConfig({
  plugins: [vue()],
  base: './',
  build: {
    outDir: '../app/src/main/assets/www',
    emptyOutDir: true,
    assetsInlineLimit: 0
  },
  server: {
    host: '127.0.0.1',
    port: 5173
  }
})