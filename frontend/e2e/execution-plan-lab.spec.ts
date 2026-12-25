import { expect, test } from '@playwright/test'

/** SQL-01 (#136): a btree index turns the Seq Scan into an Index Scan, and the index is rolled back afterwards. */
test('an index on order_no turns the Seq Scan into an Index Scan', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/execution-plan')
  await page
    .getByRole('list', { name: 'Scenario list' })
    .getByRole('button', { name: 'A btree index on order_no turns the Seq Scan into an Index Scan for 1 row' })
    .click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Results' }).getByLabel('Unexpected outcome')).toHaveCount(0)
  await expect(page.getByRole('list', { name: 'Trace events' })).toContainText('/api/v1/labs/database/execution-plan/with-index')
  const calculations = page.getByRole('list', { name: 'Values the JVM computed at the selected event' })
  await expect(calculations).toContainText('Index Scan')
  await expect(calculations).toContainText('lab indexes left after rollback')
  expect(errors).toEqual([])
})
