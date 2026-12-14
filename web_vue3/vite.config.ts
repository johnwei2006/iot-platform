import { fileURLToPath, URL } from 'node:url';
import { defineConfig } from 'vite';
import vue from '@vitejs/plugin-vue';
import { viteMockServe } from 'vite-plugin-mock';

// https://vitejs.dev/config/
export default defineConfig({
  plugins: [
    vue(),
    // 开发环境模拟接口：vite-plugin-mock 仅在 dev（serve）加载，生产构建不注入
    viteMockServe({ mockPath: 'mock' }),
  ],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
    // 单一实例约束：vue/pinia 等运行时若被打进两份，store 会读不到 active pinia，
    // 表现为启动即抛 "Cannot read properties of undefined (reading '_s')" 白屏。
    dedupe: [
      'vue',
      'vue-router',
      'vue-i18n',
      'pinia',
      'element-plus',
      '@element-plus/icons-vue',
    ],
  },
  server: {
    port: 5173,
    open: true,
    proxy: {
      // 开发环境接口代理：将 /api 转发到 platform_java 后台（端口 9002）
      '/api': {
        target: 'http://localhost:9002',
        changeOrigin: true,
      },
      // 鉴权接口代理到独立 auth-service；rewrite 去掉 /auth-api 前缀后再转发
      '/auth-api': {
        target: 'http://localhost:9000',
        changeOrigin: true,
        rewrite: (path) => path.replace(/^\/auth-api/, ''),
      },
      // 系统管理接口代理到独立 admin-service；rewrite 去掉 /admin-api 前缀
      '/admin-api': {
        target: 'http://localhost:9001',
        changeOrigin: true,
        rewrite: (path) => path.replace(/^\/admin-api/, ''),
      },
      // 网关认证记录接口代理到 ProxyTcp（端口 8010）；rewrite 去掉 /proxy-api 前缀
      '/proxy-api': {
        target: 'http://localhost:8010',
        changeOrigin: true,
        rewrite: (path) => path.replace(/^\/proxy-api/, ''),
      },
      // AI 助手接口代理到 iot-ai（端口 9010）；rewrite 去掉 /ai-api 前缀
      '/ai-api': {
        target: 'http://localhost:9010',
        changeOrigin: true,
        rewrite: (path) => path.replace(/^\/ai-api/, ''),
      },
    },
  },
  build: {
    target: 'es2022',
    sourcemap: false,
    chunkSizeWarningLimit: 1500,
  },
});
