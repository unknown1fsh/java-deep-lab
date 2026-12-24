import { expect, test } from '@playwright/test'

/** CC-02 (#103): 2 000 sleeping tasks finish far faster on virtual threads than on a 100-thread platform pool. */
test('blocking tasks finish faster on virtual threads than on a bounded platform pool', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/virtual-threads')
  await page
    .getByRole('list', { name: 'Scenario list' })
    .getByRole('button', { name: '2 000 sleeping tasks finish far faster on virtual threads' })
    .click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Results' }).getByLabel('Unexpected outcome')).toHaveCount(0)
  await expect(page.getByRole('list', { name: 'Trace events' })).toContainText('/api/v1/labs/concurrency/virtual/blocking-tasks')
  const calculations = page.getByRole('list', { name: 'Values the JVM computed at the selected event' })
  await expect(calculations).toContainText('virtual faster than half the platform time')
  expect(errors).toEqual([])
})
