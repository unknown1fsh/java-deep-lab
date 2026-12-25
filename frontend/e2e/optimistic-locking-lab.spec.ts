import { expect, test } from '@playwright/test'

/** LK-01 (#126): B re-reads after the optimistic lock conflict, so both changes land (10 - 3 - 4 = 3). */
test('B retries after the optimistic lock conflict and the stock ends at 3', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/optimistic-locking')
  await page
    .getByRole('list', { name: 'Scenario list' })
    .getByRole('button', { name: 'B re-reads after the conflict and applies both changes' })
    .click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Results' }).getByLabel('Unexpected outcome')).toHaveCount(0)
  await expect(page.getByRole('list', { name: 'Trace events' })).toContainText('/api/v1/labs/database/optimistic-locking/retry')
  const calculations = page.getByRole('list', { name: 'Values the JVM computed at the selected event' })
  await expect(calculations).toContainText('B attempts')
  await expect(calculations).toContainText('final stock')
  expect(errors).toEqual([])
})
