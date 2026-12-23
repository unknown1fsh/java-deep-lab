import { expect, test, type Page } from '@playwright/test'

/**
 * Post-deploy smoke test (#37): the real user path against a running deployment, frontend and backend from one
 * origin. Read-only apart from one scenario run, whose data the public demo resets on its own schedule.
 *
 *   E2E_BASE_URL=https://javadeeplab.dev npx playwright test -c playwright.live.config.ts
 */

declare global {
  interface Window {
    __cspViolations?: string[]
  }
}

/**
 * Uncaught errors and CSP violations: a strict CSP that blocks part of the app must fail the smoke test.
 * Violations are collected from the page's own securitypolicyviolation events: Chromium does not report them all
 * through Playwright's console event.
 */
async function trackProblems(page: Page) {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(`pageerror: ${error.message}`))
  await page.addInitScript(() => {
    window.__cspViolations = []
    document.addEventListener('securitypolicyviolation', (event) => {
      window.__cspViolations?.push(`${event.effectiveDirective} ${event.blockedURI}`)
    })
  })
  return async () => [...errors, ...(await page.evaluate(() => window.__cspViolations ?? []))]
}

test('home page, deep link and a live scenario with streamed trace events', async ({ page }) => {
  const problems = await trackProblems(page)

  await page.goto('/')
  await expect(page.getByRole('heading', { level: 1, name: 'Java Deep Lab' })).toBeVisible()
  await page.getByRole('link', { name: /First lab: Product CRUD Lab/ }).click()
  await expect(page.getByRole('heading', { level: 1, name: 'Product CRUD Lab' })).toBeVisible()

  // A client route survives a full reload: the server answers it with the app shell.
  await page.reload()
  await expect(page.getByRole('heading', { level: 1, name: 'Product CRUD Lab' })).toBeVisible()
  await expect(page.getByTestId('auto-reset-note')).toBeVisible()

  await page
    .getByRole('list', { name: 'Scenario list' })
    .getByRole('button', { name: 'PATCH: partial update and dirty checking' })
    .click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  // The events arrive over SSE: they can only show up if the stream works through the platform's router.
  const timeline = page.getByRole('list', { name: 'Trace events' })
  await expect(timeline).toContainText('200 PATCH /api/v1/products/3')
  // No UPDATE assertion: if an earlier visitor already patched the price, dirty checking rightly skips it.
  await expect(timeline).toContainText('SELECT product')
  await expect(page.getByTestId('layer-DATABASE')).toHaveAttribute('data-visited', 'true')

  // The source viewer lazy-loads Monaco, which injects its own styles: the CSP must allow them.
  await page.getByRole('tab', { name: 'Source' }).click()
  await expect(page.locator('.monaco-editor').first()).toBeVisible()

  expect(await problems()).toEqual([])
})

test('closed surfaces stay closed in the deployment', async ({ request }) => {
  expect((await request.get('/actuator/health')).ok()).toBeTruthy()
  expect((await request.get('/v3/api-docs')).status()).not.toBe(200)
  expect((await request.get('/actuator/env')).status()).not.toBe(200)

  const runtime = await request.get('/api/v1/runtime')
  expect(runtime.ok()).toBeTruthy()
  expect(await runtime.json()).toMatchObject({ publicDemo: true })
})
