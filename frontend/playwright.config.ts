import { defineConfig } from '@playwright/test'

export default defineConfig({
  testDir: './e2e',
  timeout: 35000,
  expect: { timeout: 9000 },
  use: {
    baseURL: process.env.E2E_URL || 'http://127.0.0.1:4173',
    channel: process.env.PLAYWRIGHT_CHANNEL,
    screenshot: 'only-on-failure',
  },
  workers: 1,
  webServer: process.env.E2E_URL
    ? undefined
    : {
        command: 'npm run preview -- --host 127.0.0.1 --port 4173 --strictPort',
        url: 'http://127.0.0.1:4173',
        reuseExistingServer: true,
      },
})
