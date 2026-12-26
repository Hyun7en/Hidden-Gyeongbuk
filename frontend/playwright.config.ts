import { defineConfig } from '@playwright/test'

// 배포용 빌드로 핵심 흐름을 확인한다. 백엔드와 카카오 지도는 e2e/fixtures.ts가 대신 답한다.
const PORT = 4173
// 가짜 지도 키로 만든 빌드라 배포에 쓰는 dist와 섞이지 않게 따로 둔다.
const OUT = 'node_modules/.e2e-dist'

export default defineConfig({
  testDir: './e2e',
  forbidOnly: !!process.env.CI,
  reporter: 'list',
  use: {
    baseURL: `http://localhost:${PORT}`,
    locale: 'en-US',
    timezoneId: 'Asia/Seoul',
    permissions: ['clipboard-read', 'clipboard-write'],
    screenshot: 'only-on-failure',
    trace: 'retain-on-failure',
  },
  projects: [
    { name: 'phone-light', use: { viewport: { width: 390, height: 844 }, hasTouch: true, colorScheme: 'light' } },
    { name: 'phone-dark', use: { viewport: { width: 390, height: 844 }, hasTouch: true, colorScheme: 'dark' } },
    { name: 'pc-light', use: { viewport: { width: 1440, height: 900 }, colorScheme: 'light' } },
    { name: 'pc-dark', use: { viewport: { width: 1440, height: 900 }, colorScheme: 'dark' } },
  ],
  webServer: {
    command: `npx vite build --outDir ${OUT} --emptyOutDir && npx vite preview --outDir ${OUT} --port ${PORT} --strictPort`,
    env: { VITE_KAKAO_MAP_KEY: 'e2e' },
    url: `http://localhost:${PORT}`,
    reuseExistingServer: !process.env.CI,
  },
})
