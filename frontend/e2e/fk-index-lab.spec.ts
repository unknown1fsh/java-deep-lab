import { expect, test } from '@playwright/test'

/** NEW-04 (#142): without an index on the child's foreign key column, deleting a parent scans the whole child table. */
test('deleting a childless parent scans the child table when the foreign key has no index', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/fk-index')
  await page
    .getByRole('list', { name: 'Scenario list' })
    .getByRole('button', {
      name: 'no-index: deleting a parent with no children still makes PostgreSQL scan the whole child table once',
    })
    .click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Results' }).getByLabel('Unexpected outcome')).toHaveCount(0)
  await expect(page.getByRole('list', { name: 'Trace events' })).toContainText('/api/v1/labs/database/fk-index/no-index')
  const calculations = page.getByRole('list', { name: 'Values the JVM computed at the selected event' })
  await expect(calculations).toContainText('child seq_scan delta')
  await expect(calculations).toContainText('rows unchanged after request')
  expect(errors).toEqual([])
})
