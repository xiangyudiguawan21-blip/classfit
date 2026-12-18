import vue from '@vitejs/plugin-vue'
import { defineConfig, loadEnv } from 'vite'
import { adminMock } from './mock/admin'

export default defineConfig(({ mode, command, isPreview }) => {
  const env = loadEnv(mode, process.cwd())
  const useMock = command === 'serve' && !isPreview && env.VITE_USE_MOCK === 'true'

  return {
    plugins: [vue(), ...(useMock ? [adminMock()] : [])],
    server: {
      proxy: !useMock && env.VITE_API_TARGET ? {
        '/dev-api': {
          target: env.VITE_API_TARGET,
          changeOrigin: true,
          rewrite: (path) => path.replace(/^\/dev-api/, ''),
        },
      } : undefined,
    },
    preview: { proxy: {} },
  }
})
