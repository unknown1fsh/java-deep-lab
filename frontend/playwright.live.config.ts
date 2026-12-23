import { defineConfig, devices } from '@playwright/test'

/**
 * Smoke test against a running deployment (#37): no local servers are started.
 * E2E_BASE_URL names the deployment, e.g. https://javadeeplab.dev or a local jar on http://localhost:8090.
 */
const baseURL = process.env.E2E_BASE_URL
if (!baseURL) {
  throw new Error('Set E2E_BASE_URL to the deployment under test, e.g. https://javadeeplab.dev')
}

export default defineConfig({
  testDir: './e2e-live',
  fullyParallel: false,
  workers: 1,
  retries: process.env.CI ? 2 : 0,
  timeout: 90_000,
  expect: { timeout: 20_000 },
  reporter: [['list'], ['html', { open: 'never', outputFolder: 'playwright-report-live' }]],
  use: {
    baseURL,
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
  },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'], viewport: { width: 1600, height: 900 } } }],
})
