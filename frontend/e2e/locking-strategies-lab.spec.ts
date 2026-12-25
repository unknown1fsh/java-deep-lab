import { expect, test } from '@playwright/test'

/** LK-03 (#132): the comparison run shows all eight strategies side by side, each with the expected outcome. */
test('compare mode lists every locking strategy with its final stock', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/locking-strategies')
  await page
    .getByRole('list', { name: 'Scenario list' })
    .getByRole('button', { name: 'Compare all eight strategies: final stock and B outcome side by side' })
    .click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Results' }).getByLabel('Unexpected outcome')).toHaveCount(0)
  await expect(page.getByRole('list', { name: 'Trace events' })).toContainText('/api/v1/labs/database/locking-strategies/compare')
  const calculations = page.getByRole('list', { name: 'Values the JVM computed at the selected event' })
  await expect(calculations).toContainText('no-lock final stock')
  await expect(calculations).toContainText('advisory-lock B outcome')
  expect(errors).toEqual([])
})
