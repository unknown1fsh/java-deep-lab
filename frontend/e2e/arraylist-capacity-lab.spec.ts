import { expect, test } from '@playwright/test'

/** CO-02 (#93): the modelled ArrayList grows from 10 by 1.5× and copies 202 elements over 100 adds. */
test('default growth starts at 10, grows 1.5× and matches 202 copied elements', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/arraylist-capacity')
  await expect(page.getByRole('heading', { level: 1, name: 'ArrayList Capacity Lab' })).toBeVisible()
  await page.getByRole('list', { name: 'Scenario list' }).getByRole('button', { name: 'Default growth: 10, then 1.5×' }).click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Results' }).getByLabel('Unexpected outcome')).toHaveCount(0)
  const timeline = page.getByRole('list', { name: 'Trace events' })
  await expect(timeline).toContainText('200 POST /api/v1/labs/collections/arraylist/default-growth')

  // The lab follows the last event (the real ArrayList check); select the modelled note to see the allocations.
  await timeline.getByRole('button', { name: /Modelled capacity: 7 array allocation/ }).click()
  const calculations = page.getByRole('list', { name: 'Values the JVM computed at the selected event' })
  await expect(calculations).toContainText('10 → 15')
  await expect(calculations.getByTestId('calc-9')).toContainText('202')
  await expect(calculations.getByTestId('calc-9')).toContainText('matches')
  expect(errors).toEqual([])
})
