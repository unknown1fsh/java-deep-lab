import AxeBuilder from '@axe-core/playwright'
import { expect, test, type Locator, type Page } from '@playwright/test'

/** The sidebar lists every catalog module, so the tab cycle grows with each new lab: bound it by the page's tab stops. */
const TAB_STOPS = 'a[href], button:not([disabled]), input, select, textarea, [tabindex]:not([tabindex="-1"])'

async function tabTo(page: Page, target: Locator) {
  const limit = (await page.locator(TAB_STOPS).count()) + 10
  for (let attempt = 0; attempt < limit; attempt += 1) {
    if (await target.and(page.locator(':focus')).count()) return
    await page.keyboard.press('Tab')
  }
  await expect(target).toBeFocused()
}

test('the lab can be run and replayed with the keyboard and has no serious axe violations', async ({ page }, testInfo) => {
  await page.goto('/')
  await page.getByRole('link', { name: /First lab: Product CRUD Lab/ }).click()
  const scenario = page.getByRole('list', { name: 'Scenario list' }).getByRole('button', { name: 'Product details and ETag' })
  await tabTo(page, scenario)
  await expect(scenario).toHaveCSS('outline-style', 'solid')
  await page.keyboard.press('Enter')
  await expect(scenario).toHaveAttribute('aria-current', 'true')
  await expect(page.getByLabel('Product ID', { exact: true })).not.toHaveValue('')
  await page.keyboard.press('Control+Enter')
  await expect(page.getByRole('list', { name: 'Trace events' })).toContainText('200 GET')

  const inspector = page.getByRole('tab', { name: 'Inspector' })
  await tabTo(page, inspector)
  await page.keyboard.press('ArrowRight')
  const sql = page.getByRole('tab', { name: 'SQL', exact: true })
  await expect(sql).toBeFocused()
  await expect(sql).toHaveAttribute('aria-selected', 'true')
  await expect(page.getByRole('tabpanel')).toContainText('SELECT product')

  const start = page.getByRole('button', { name: 'Back to start' })
  await tabTo(page, start)
  await page.keyboard.press('Enter')
  await expect(page.getByRole('button', { name: 'Replay', exact: true })).toBeVisible()
  await page.keyboard.press('Tab')
  await expect(page.getByRole('button', { name: 'Play (Space)', exact: true })).toBeFocused()
  await page.keyboard.press('Enter')
  await expect(page.getByRole('button', { name: 'Pause (Space)', exact: true })).toBeVisible()

  const report = await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa']).analyze()
  await testInfo.attach('axe-report', { body: JSON.stringify(report, null, 2), contentType: 'application/json' })
  const blocking = report.violations.filter(({ impact }) => impact === 'critical' || impact === 'serious')
  expect(
    blocking.map(({ id, nodes }) => ({ id, nodes: nodes.map(({ target, failureSummary }) => ({ target, failureSummary })) })),
  ).toEqual([])
})
