import { expect, test } from '@playwright/test'

/** LK-02 (#128): SKIP LOCKED lets B take the free jobs while A holds job-1 and job-2. */
test('SKIP LOCKED hands B the unlocked jobs', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/pessimistic-locking')
  await page
    .getByRole('list', { name: 'Scenario list' })
    .getByRole('button', { name: 'SKIP LOCKED lets B take job-3, job-4 and job-5 while A holds job-1 and job-2' })
    .click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Results' }).getByLabel('Unexpected outcome')).toHaveCount(0)
  await expect(page.getByRole('list', { name: 'Trace events' })).toContainText(
    '/api/v1/labs/database/pessimistic-locking/skip-locked',
  )
  const calculations = page.getByRole('list', { name: 'Values the JVM computed at the selected event' })
  await expect(calculations).toContainText('jobs B got')
  await expect(calculations).toContainText('job-3,job-4,job-5')
  expect(errors).toEqual([])
})
