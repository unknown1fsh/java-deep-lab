import { expect, test } from '@playwright/test'

/** JVM-01 (#99): a separate -Xmx64m JVM keeps every 1 MB array and really dies of "Java heap space". */
test('the isolated child JVM runs out of heap while the lab server stays up', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/jvm-memory')
  await page
    .getByRole('list', { name: 'Scenario list' })
    .getByRole('button', { name: 'Retained arrays run out of memory' })
    .click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Results' }).getByLabel('Unexpected outcome')).toHaveCount(0)
  await expect(page.getByRole('list', { name: 'Trace events' })).toContainText('/api/v1/labs/jvm/memory/heap-oom')

  const calculations = page.getByRole('list', { name: 'Values the JVM computed at the selected event' })
  await expect(calculations).toContainText('Java heap space')
  expect(errors).toEqual([])
})
