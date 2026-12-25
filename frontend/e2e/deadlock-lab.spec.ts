import { expect, test } from '@playwright/test'

/** DB-01 (#134): a real deadlock is resolved by PostgreSQL, which aborts exactly one transaction with 40P01. */
test('opposite lock order deadlocks and PostgreSQL aborts one side', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/deadlock')
  await page
    .getByRole('list', { name: 'Scenario list' })
    .getByRole('button', { name: 'Opposite lock order deadlocks: one transaction is aborted with SQLSTATE 40P01' })
    .click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Results' }).getByLabel('Unexpected outcome')).toHaveCount(0)
  await expect(page.getByRole('list', { name: 'Trace events' })).toContainText('/api/v1/labs/database/deadlock/deadlock')
  const calculations = page.getByRole('list', { name: 'Values the JVM computed at the selected event' })
  await expect(calculations).toContainText('deadlocks detected (40P01)')
  await expect(calculations).toContainText('final balance sum')
  expect(errors).toEqual([])
})
