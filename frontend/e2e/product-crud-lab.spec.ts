import { readFileSync } from 'node:fs'
import { expect, test, type APIRequestContext, type Page } from '@playwright/test'

const BACKEND = 'http://localhost:8080'
const PANEL_FAILED = /panel could not be rendered/

/** Every test starts from the lab's synthetic seed data, so a PATCH always changes the price. */
async function resetLab(request: APIRequestContext) {
  const login = await request.post(`${BACKEND}/api/v1/auth/demo-login`, { data: { username: 'admin' } })
  expect(login.ok()).toBeTruthy()
  const { accessToken } = (await login.json()) as { accessToken: string }
  const reset = await request.post(`${BACKEND}/api/v1/laboratories/product-crud/reset`, {
    headers: { Authorization: `Bearer ${accessToken}` },
  })
  expect(reset.ok()).toBeTruthy()
}

/** Opens Product CRUD Lab the way a user does, runs one scenario and waits until its last trace is complete. */
async function runScenario(page: Page, scenarioTitle: string, finalResponse: string) {
  await page.goto('/')
  await page.getByRole('link', { name: /First lab: Product CRUD Lab/ }).click()
  await expect(page.getByRole('heading', { level: 1, name: 'Product CRUD Lab' })).toBeVisible()

  await page.getByRole('list', { name: 'Scenario list' }).getByRole('button', { name: scenarioTitle }).click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  const results = page.getByRole('list', { name: 'Results' })
  await expect(results.getByLabel('Unexpected outcome')).toHaveCount(0)
  await expect(page.getByRole('list', { name: 'Trace events' })).toContainText(finalResponse)
  return results
}

function trackPageErrors(page: Page) {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))
  return errors
}

test.beforeEach(async ({ request }) => {
  await resetLab(request)
})

test('PATCH: dirty checking produces an UPDATE and a PostUpdate entity event', async ({ page }) => {
  const errors = trackPageErrors(page)
  await runScenario(page, 'PATCH: partial update and dirty checking', '200 PATCH /api/v1/products/3')

  const timeline = page.getByRole('list', { name: 'Trace events' })
  await expect(timeline).toContainText('UPDATE product')
  await expect(timeline).toContainText(/PostUpdate Product#3 dirty=\[price/)

  await expect(page.getByTestId('layer-HIBERNATE')).toHaveAttribute('data-visited', 'true')
  await expect(page.getByTestId('layer-DATABASE')).toHaveAttribute('data-visited', 'true')

  // TE-07: the Tomcat connector steps are drawn as a SIMULATED node, distinct from the observed Servlet node.
  await expect(page.getByTestId('layer-CONTAINER')).toHaveAttribute('data-observation', 'SIMULATED')
  await expect(page.getByTestId('layer-CONTAINER-simulated')).toHaveText(/simulated/i)
  await expect(page.getByTestId('layer-SERVLET')).toHaveAttribute('data-observation', 'OBSERVED')
  await expect(page.getByTestId('layer-SERVLET-simulated')).toHaveCount(0)
  await timeline.getByRole('button', { name: /Connector: accept \+ parse HTTP/ }).click()
  await expect(page.getByTestId('simulated-note')).toContainText('educational simulation')

  // Regression (SQL tab crashed on queryParameters): the SQL panel must render the statements.
  await page.getByRole('tab', { name: 'SQL' }).click()
  const sql = page.getByRole('tabpanel')
  await expect(sql).toContainText('UPDATE product')
  await expect(sql).toContainText('parameters:')
  await expect(page.getByText(PANEL_FAILED)).toHaveCount(0)
  expect(errors).toEqual([])
})

test('duplicate SKU: the INSERT fails, the transaction rolls back and the API answers 409', async ({ page }) => {
  const results = await runScenario(page, 'Duplicate SKU (constraint violation and rollback)', '409 POST /api/v1/products')
  await expect(results).toContainText('409')

  await expect(page.getByRole('list', { name: 'Trace events' })).toContainText('ROLLBACK TX-1')
  await expect(page.getByTestId('layer-TRANSACTION')).toHaveAttribute('data-failed', 'true')

  await page.getByRole('tab', { name: 'SQL' }).click()
  const failedInsert = page.getByRole('tabpanel').getByRole('listitem').filter({ hasText: 'INSERT product' })
  await expect(failedInsert).toContainText('ERROR')
  await expect(page.getByText(PANEL_FAILED)).toHaveCount(0)
})

test('forbidden delete: 403 before the controller, no SQL at all', async ({ page }) => {
  const results = await runScenario(page, 'Delete without permission (403 Forbidden)', '403 DELETE /api/v1/products/12')
  await expect(results).toContainText('403')

  await expect(page.getByRole('list', { name: 'Trace events' })).toContainText('Authorization denied')
  await expect(page.getByTestId('layer-SECURITY')).toHaveAttribute('data-failed', 'true')
  await expect(page.getByTestId('layer-CONTROLLER')).toHaveAttribute('data-visited', 'false')
  await expect(page.getByTestId('layer-DATABASE')).toHaveAttribute('data-visited', 'false')

  await page.getByRole('tab', { name: 'SQL' }).click()
  await expect(page.getByRole('tabpanel')).toContainText('No SQL in this trace')
})

test('every right-hand tab opens without a panel error', async ({ page }) => {
  const errors = trackPageErrors(page)
  await runScenario(page, 'PATCH: partial update and dirty checking', '200 PATCH /api/v1/products/3')

  for (const name of ['Inspector', 'SQL', 'Source', 'Mentor', 'Theory', 'Interview']) {
    const tab = page.getByRole('tab', { name })
    await tab.click()
    await expect(tab).toHaveAttribute('aria-selected', 'true')
    await expect(page.getByRole('tabpanel')).not.toBeEmpty()
    await expect(page.getByText(PANEL_FAILED), `${name} tab fell back to the error boundary`).toHaveCount(0)
  }
  expect(errors).toEqual([])
})

test('language: English by default, one click to Turkish, choice survives a reload', async ({ page }) => {
  await page.goto('/')

  // Default is English (issue #33).
  await expect(page.getByRole('heading', { level: 1, name: 'Java Deep Lab' })).toBeVisible()
  await expect(page.getByText(/Watch where a request really goes/)).toBeVisible()
  await expect(page.locator('html')).toHaveAttribute('lang', 'en')
  await page.screenshot({ path: 'test-results/language-en.png' })

  // One click switches the whole UI without a reload.
  await page.getByRole('group', { name: 'Language' }).getByRole('button', { name: 'tr' }).click()
  await expect(page.getByText(/Servlet Filter'dan PostgreSQL commit'ine kadar/)).toBeVisible()
  await expect(page.locator('html')).toHaveAttribute('lang', 'tr')
  await expect(page.getByText(/Watch where a request really goes/)).toHaveCount(0)
  await page.screenshot({ path: 'test-results/language-tr.png' })

  // The choice is remembered across reloads (localStorage).
  await page.reload()
  await expect(page.getByText(/Servlet Filter'dan PostgreSQL commit'ine kadar/)).toBeVisible()
  await expect(page.locator('html')).toHaveAttribute('lang', 'tr')

  // And back to English.
  await page.getByRole('group', { name: 'Dil' }).getByRole('button', { name: 'en' }).click()
  await expect(page.getByText(/Watch where a request really goes/)).toBeVisible()
  await expect(page.locator('html')).toHaveAttribute('lang', 'en')
})

const labContent = new URL('../../backend/src/main/resources/laboratories/labs/', import.meta.url)
const { scenarios } = JSON.parse(readFileSync(new URL('product-crud.json', labContent), 'utf8')) as {
  scenarios: { id: string; title: string; steps: { label: string }[] }[]
}
const turkishContent = JSON.parse(readFileSync(new URL('i18n/product-crud.tr.json', labContent), 'utf8')) as Record<
  string,
  string
>

for (const [index, scenario] of scenarios.entries()) {
  for (const lang of ['en', 'tr'] as const) {
    test(`runs ${scenario.id} in ${lang}`, async ({ page }) => {
      const tr = lang === 'tr'
      await page.goto(`/?lang=${lang}`)
      await page
        .getByRole('link', { name: /Product CRUD Lab/ })
        .first()
        .click()
      const title = tr ? turkishContent[`/scenarios/${index}/title`] : scenario.title
      await page
        .getByRole('list', { name: tr ? 'Senaryo listesi' : 'Scenario list' })
        .getByRole('button', { name: title, exact: true })
        .click()
      if (scenario.id === 'login-success') {
        await page.getByLabel(tr ? 'Parola' : 'Password', { exact: true }).fill('DeepLab!2026')
      }
      await page.getByRole('button', { name: tr ? /Senaryoyu çalıştır/ : /Run scenario/ }).click()

      const results = page.getByRole('list', { name: tr ? 'Sonuçlar' : 'Results' })
      await expect(results.getByRole('listitem')).toHaveCount(scenario.steps.length)
      for (const [stepIndex, step] of scenario.steps.entries()) {
        const label = tr ? turkishContent[`/scenarios/${index}/steps/${stepIndex}/label`] : step.label
        await expect(results.getByText(label, { exact: true })).toBeVisible()
      }
      await expect(results.getByLabel(tr ? 'Beklenen sonuç değil' : 'Unexpected outcome')).toHaveCount(0)
    })
  }
}

test('Compare: PUT vs PATCH side by side with query counts and UPDATE columns (TE-01)', async ({ page }) => {
  const errors = trackPageErrors(page)
  // Both scenarios must run in ONE page load: the trace store lives in memory, so a reload would
  // wipe the first run's traces. Navigate once and run both scenarios through the UI.
  await page.goto('/')
  await page.getByRole('link', { name: /First lab: Product CRUD Lab/ }).click()
  await expect(page.getByRole('heading', { level: 1, name: 'Product CRUD Lab' })).toBeVisible()

  const scenarios = page.getByRole('list', { name: 'Scenario list' })
  const results = page.getByRole('list', { name: 'Results' })
  const runs: [string, string][] = [
    ['PUT: full update', '200 PUT /api/v1/products/2'],
    ['PATCH: partial update and dirty checking', '200 PATCH /api/v1/products/3'],
  ]
  for (const [title, finalResponse] of runs) {
    await scenarios.getByRole('button', { name: title }).click()
    await page.getByRole('button', { name: /Run scenario/ }).click()
    await expect(results.getByLabel('Unexpected outcome')).toHaveCount(0)
    await expect(page.getByRole('list', { name: 'Trace events' })).toContainText(finalResponse)
  }

  await page.getByRole('tab', { name: 'Compare' }).click()
  await page.getByTestId('compare-toggle').click()
  await page.getByTestId('trace-chip').filter({ hasText: 'PUT' }).first().click()
  await page.getByTestId('trace-chip').filter({ hasText: 'PATCH' }).first().click()

  const panel = page.getByTestId('compare-panel')
  // Both executions are identified by method (their request titles appear in the aligned rows).
  await expect(panel).toContainText('PUT /api/v1/products/2')
  await expect(panel).toContainText('PATCH /api/v1/products/3')
  await expect(panel).toContainText('SQL statements')
  await expect(panel).toContainText('UPDATE product')
  // The UPDATE-columns card lists the touched columns of both sides.
  await expect(panel.getByTestId('compare-update-columns')).toContainText('price')
  await expect(panel.getByTestId('compare-update-columns').getByText('name', { exact: true }).first()).toBeVisible()
  // Steps that only one execution performed stay highlighted on their side.
  await expect(panel.getByTestId('compare-rows')).toContainText('UPDATE product')

  await expect(page.getByText(PANEL_FAILED)).toHaveCount(0)
  expect(errors).toEqual([])
})

test('Compare: PATCH with and without @DynamicUpdate differ in UPDATE columns (NEW-01)', async ({ page }) => {
  const errors = trackPageErrors(page)
  // One page load again: the in-memory trace store must keep both runs.
  await page.goto('/')
  await page.getByRole('link', { name: /First lab: Product CRUD Lab/ }).click()
  await expect(page.getByRole('heading', { level: 1, name: 'Product CRUD Lab' })).toBeVisible()

  const scenarios = page.getByRole('list', { name: 'Scenario list' })
  const results = page.getByRole('list', { name: 'Results' })
  const runs: [string, string][] = [
    ['PATCH: partial update and dirty checking', '200 PATCH /api/v1/products/3'],
    ['PATCH with @DynamicUpdate: only the dirty columns', '200 PATCH /api/v1/products/3/dynamic'],
  ]
  for (const [title, finalResponse] of runs) {
    await scenarios.getByRole('button', { name: title }).click()
    await page.getByRole('button', { name: /Run scenario/ }).click()
    await expect(results.getByLabel('Unexpected outcome')).toHaveCount(0)
    await expect(page.getByRole('list', { name: 'Trace events' })).toContainText(finalResponse)
  }

  await page.getByRole('tab', { name: 'Compare' }).click()
  await page.getByTestId('compare-toggle').click()
  // The plain PATCH chip must not match the /dynamic one: exclude it by its distinct path suffix.
  await page.getByTestId('trace-chip').filter({ hasText: 'PATCH', hasNotText: '/dynamic' }).click()
  await page.getByTestId('trace-chip').filter({ hasText: '/dynamic' }).click()

  const panel = page.getByTestId('compare-panel')
  await expect(panel).toContainText('PATCH /api/v1/products/3')
  await expect(panel).toContainText('PATCH /api/v1/products/3/dynamic')
  // Write amplification made visible: the default mapping writes sku and friends, the dynamic one does not.
  const columns = panel.getByTestId('compare-update-columns')
  await expect(columns).toContainText('sku')
  await expect(columns).toContainText('price')
  // The diff summary line sits next to the column lists, inside the same section.
  await expect(panel).toContainText('7 column(s) differ')
  // The dynamic UPDATE writes only price, updated_at, updated_by and version.
  await expect(columns.getByText('stock_quantity', { exact: true })).toHaveCount(1)
  await expect(panel.getByTestId('compare-rows')).toContainText('UPDATE product')

  await expect(page.getByText(PANEL_FAILED)).toHaveCount(0)
  expect(errors).toEqual([])
})

test('Import: an exported trace file replays the same graph and timeline (TE-02)', async ({ page }) => {
  const errors = trackPageErrors(page)
  // A real backend export (the PATCH scenario's contract fixture) is what an import receives.
  const fixture = JSON.parse(
    readFileSync(new URL('../../contract/trace/fixtures/patch-product.json', import.meta.url), 'utf8'),
  ) as { events: { layer: string; status: string }[] }
  // The default filters hide the security filter chain, so the player counts fewer than 47.
  const visible = fixture.events.filter((e) => !(e.layer === 'SECURITY' && e.status === 'INFO')).length

  await page.goto('/')
  await page.getByRole('link', { name: /First lab: Product CRUD Lab/ }).click()
  await expect(page.getByRole('heading', { level: 1, name: 'Product CRUD Lab' })).toBeVisible()

  // Import through the player, the way a user shares a trace between machines.
  const fileInput = page.getByTestId('import-file-input')
  await fileInput.setInputFiles({
    name: 'trace-patch-product.json',
    mimeType: 'application/json',
    buffer: Buffer.from(JSON.stringify(fixture)),
  })

  // The trace strip shows the imported trace, badged as coming from a file, in replay mode.
  const chip = page.getByTestId('trace-chip').filter({ hasText: 'PATCH' })
  await expect(chip).toContainText('imported')
  await expect(page.getByRole('button', { name: 'Replay' })).toBeVisible()
  await expect(page.getByTestId('player-position')).toHaveText(`1 / ${visible}`)

  // Same timeline: the imported events render exactly like a live run's would.
  const timeline = page.getByRole('list', { name: 'Trace events' })
  await expect(timeline).toContainText('PATCH /api/v1/products/3')
  await page.getByRole('button', { name: 'Go to end' }).click()
  await expect(timeline).toContainText('UPDATE product')
  await expect(timeline).toContainText('200 PATCH /api/v1/products/3')
  // Same graph: every layer the export visited lights up.
  await expect(page.getByTestId('layer-HIBERNATE')).toHaveAttribute('data-visited', 'true')
  await expect(page.getByTestId('layer-DATABASE')).toHaveAttribute('data-visited', 'true')

  // An invalid file is rejected with a clear error and leaves the imported trace intact.
  await fileInput.setInputFiles({
    name: 'not-a-trace.json',
    mimeType: 'application/json',
    buffer: Buffer.from('{"format":"something-else","events":[]}'),
  })
  const error = page.getByTestId('import-error')
  await expect(error).toBeVisible()
  await expect(error).toContainText('java-deep-lab-trace/v1')
  await expect(page.getByTestId('player-position')).toHaveText(`${visible} / ${visible}`)

  await expect(page.getByText(PANEL_FAILED)).toHaveCount(0)
  expect(errors).toEqual([])
})

test('Connection pool: every transaction borrows and returns a HikariCP connection (TE-06)', async ({ page }) => {
  const errors = trackPageErrors(page)
  await runScenario(page, 'PATCH: partial update and dirty checking', '200 PATCH /api/v1/products/3')

  // The pool node sits between JDBC and DATABASE and lights up with the borrow pair.
  await expect(page.getByTestId('layer-POOL')).toHaveAttribute('data-visited', 'true')
  const timeline = page.getByRole('list', { name: 'Trace events' })
  await expect(timeline).toContainText('acquired (waited')
  await expect(timeline).toContainText('released (held')

  // The acquire event names the connection and the wait (Hibernate borrows inside doBegin, before
  // the transaction id is announced — so the acquire itself cannot name the transaction yet).
  await timeline.getByRole('button', { name: /acquired \(waited/ }).click()
  const inspector = page.getByRole('tabpanel')
  await expect(inspector).toContainText('Connection pool')
  await expect(inspector).toContainText('waitMillis')

  // Acceptance criterion: the release event names the transaction that held the connection and
  // how long it held it.
  await timeline.getByRole('button', { name: /released \(held/ }).click()
  await expect(inspector).toContainText('heldMillis')
  await expect(inspector).toContainText('TX-1')

  await expect(page.getByText(PANEL_FAILED)).toHaveCount(0)
  expect(errors).toEqual([])
})

test('Dropped events: the lab warns that the trace is incomplete (TE-08)', async ({ page }) => {
  // Overflowing the real 10,000-event queue is not repeatable; the backend side is covered by TraceMetricsTest.
  await page.route('**/api/v1/traces/stream*', (route) =>
    route.fulfill({ contentType: 'text/event-stream', body: 'event:ready\ndata:{}\n\nevent:dropped\ndata:{"total":7}\n\n' }),
  )
  await page.goto('/')
  await page.getByRole('link', { name: /First lab: Product CRUD Lab/ }).click()

  const notice = page.getByText('the server dropped 7 events')
  await expect(notice).toBeVisible()
  await page.getByRole('button', { name: 'Dismiss' }).click()
  await expect(notice).toHaveCount(0)
})

test('Jaeger link: the Inspector links the event to the same trace in Jaeger (TE-04)', async ({ page }) => {
  // With the otel profile the backend reports a Jaeger URL; here the default backend runs, so the answer is faked.
  // That the learning trace id equals the OpenTelemetry trace id is covered by OpenTelemetryBridgeIntegrationTest.
  await page.route('**/api/v1/traces/links', (route) =>
    route.fulfill({ json: { jaegerTraceUrl: 'http://jaeger.test:16686/trace/{traceId}' } }),
  )
  const errors = trackPageErrors(page)
  const patch = page.waitForResponse((response) => response.request().method() === 'PATCH')
  await runScenario(page, 'PATCH: partial update and dirty checking', '200 PATCH /api/v1/products/3')
  const traceId = (await patch).headers()['x-trace-id']
  expect(traceId).toMatch(/^[0-9a-f]{32}$/)

  const timeline = page.getByRole('list', { name: 'Trace events' })
  await timeline.getByRole('button').first().click()
  const link = page.getByRole('tabpanel').getByRole('link', { name: 'Open in Jaeger' })
  await expect(link).toHaveAttribute('href', `http://jaeger.test:16686/trace/${traceId}`)
  await expect(link).toHaveAttribute('target', '_blank')

  expect(errors).toEqual([])
})
