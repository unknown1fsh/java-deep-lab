import { expect, test } from '@playwright/test'

/** TX-01 (#120): REQUIRES_NEW commits the inner row while the outer transaction rolls back. */
test('REQUIRES_NEW keeps the inner row when the outer transaction rolls back', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/transaction-propagation')
  await page
    .getByRole('list', { name: 'Scenario list' })
    .getByRole('button', { name: 'REQUIRES_NEW commits the inner row even when the outer rolls back' })
    .click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Results' }).getByLabel('Unexpected outcome')).toHaveCount(0)
  await expect(page.getByRole('list', { name: 'Trace events' })).toContainText('/api/v1/labs/database/propagation/requires-new')
  const calculations = page.getByRole('list', { name: 'Values the JVM computed at the selected event' })
  await expect(calculations).toContainText('inner new transaction')
  await expect(calculations).toContainText('rows left after cleanup')
  expect(errors).toEqual([])
})
