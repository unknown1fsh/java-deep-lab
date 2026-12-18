import { defineConfig, devices } from '@playwright/test'

/**
 * E2E: the real user flow against a real backend and PostgreSQL.
 *
 * Locally an already running backend (8080) and Vite (5173) are reused; otherwise both are started.
 * The backend needs PostgreSQL (docs/LOCAL_SETUP.md). In CI the e2e job provides a postgres service
 * and starts the packaged jar through E2E_BACKEND_COMMAND.
 */
const isCI = !!process.env.CI
const mvnw = process.platform === 'win32' ? 'mvnw.cmd' : './mvnw'
const backendCommand =
  process.env.E2E_BACKEND_COMMAND ?? `${mvnw} -q -ntp spring-boot:run -Dspring-boot.run.profiles=education`

export default defineConfig({
  testDir: './e2e',
  // The tests share one lab database: run them one after another.
  fullyParallel: false,
  workers: 1,
  forbidOnly: isCI,
  retries: isCI ? 1 : 0,
  timeout: 60_000,
  expect: { timeout: 15_000 },
  reporter: isCI ? [['list'], ['html', { open: 'never' }]] : [['list'], ['html', { open: 'on-failure' }]],
  use: {
    baseURL: 'http://127.0.0.1:5173',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
    video: 'retain-on-failure',
  },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'], viewport: { width: 1600, height: 900 } } }],
  webServer: [
    {
      command: backendCommand,
      cwd: '../backend',
      url: 'http://localhost:8080/actuator/health',
      reuseExistingServer: !isCI,
      timeout: 240_000,
      stdout: 'ignore',
      stderr: 'pipe',
    },
    {
      command: 'npm run dev',
      url: 'http://127.0.0.1:5173',
      reuseExistingServer: !isCI,
      timeout: 60_000,
    },
  ],
})
