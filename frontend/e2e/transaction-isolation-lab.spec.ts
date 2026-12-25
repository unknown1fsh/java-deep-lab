import { expect, test } from '@playwright/test'

/** TX-02 (#122): REPEATABLE READ turns a lost update into a serialization failure. */
test('REPEATABLE READ aborts the second writer with SQLSTATE 40001', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/transaction-isolation')
  await page
    .getByRole('list', { name: 'Scenario list' })
    .getByRole('button', { name: 'REPEATABLE READ aborts B with SQLSTATE 40001 and keeps 110' })
    .click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Results' }).getByLabel('Unexpected outcome')).toHaveCount(0)
  await expect(page.getByRole('list', { name: 'Trace events' })).toContainText(
    '/api/v1/labs/database/isolation/lost-update-repeatable',
  )
  const calculations = page.getByRole('list', { name: 'Values the JVM computed at the selected event' })
  await expect(calculations).toContainText('40001')
  await expect(calculations).toContainText('rows left after cleanup')
  expect(errors).toEqual([])
})
