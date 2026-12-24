import { expect, test } from '@playwright/test'

/** JC-03 (#86): money with double and BigDecimal, computed by the real JVM. */
test('HALF_UP drifts to 0.58, HALF_EVEN keeps 0.56', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/bigdecimal-money')
  await expect(page.getByRole('heading', { level: 1, name: 'BigDecimal Money Lab' })).toBeVisible()
  await page.getByRole('list', { name: 'Scenario list' }).getByRole('button', { name: 'HALF_UP vs. HALF_EVEN' }).click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Results' }).getByLabel('Unexpected outcome')).toHaveCount(0)
  const timeline = page.getByRole('list', { name: 'Trace events' })
  await expect(timeline).toContainText('200 POST /api/v1/labs/java-core/money/rounding-bias')

  // The lab opens on the calculations tab and follows the last event: the rounding note.
  const calculations = page.getByRole('list', { name: 'Values the JVM computed at the selected event' })
  await expect(calculations.getByTestId('calc-1')).toContainText('0.58')
  await expect(calculations.getByTestId('calc-1')).toContainText('differs')
  await expect(calculations.getByTestId('calc-2')).toContainText('matches')
  expect(errors).toEqual([])
})
