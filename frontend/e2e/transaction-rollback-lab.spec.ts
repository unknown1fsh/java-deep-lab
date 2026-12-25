import { expect, test } from '@playwright/test'

/** TX-03 (#124): a checked exception does not roll back by default, so the row is committed. */
test('a checked exception commits the transaction by default', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/transaction-rollback')
  await page
    .getByRole('list', { name: 'Scenario list' })
    .getByRole('button', { name: 'A checked exception commits by default' })
    .click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Results' }).getByLabel('Unexpected outcome')).toHaveCount(0)
  await expect(page.getByRole('list', { name: 'Trace events' })).toContainText('/api/v1/labs/database/rollback/checked-exception')
  const calculations = page.getByRole('list', { name: 'Values the JVM computed at the selected event' })
  await expect(calculations).toContainText('LabCheckedException')
  await expect(calculations).toContainText('transaction rolled back')
  expect(errors).toEqual([])
})
