import { expect, test } from '@playwright/test'

/** JPA-02 (#116): a lazy collection read in a loop runs one SELECT for the orders plus one per order. */
test('a lazy collection in a loop runs 1 + 100 SQL statements', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/n-plus-one')
  await page
    .getByRole('list', { name: 'Scenario list' })
    .getByRole('button', { name: 'A lazy collection in a loop runs 1 + 100 queries' })
    .click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Results' }).getByLabel('Unexpected outcome')).toHaveCount(0)
  await expect(page.getByRole('list', { name: 'Trace events' })).toContainText('/api/v1/labs/database/n-plus-one/naive-loop')
  const calculations = page.getByRole('list', { name: 'Values the JVM computed at the selected event' })
  await expect(calculations).toContainText('SQL statements')
  await expect(calculations).toContainText('101')
  expect(errors).toEqual([])
})
