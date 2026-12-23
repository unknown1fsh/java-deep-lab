import { expect, test } from '@playwright/test'

/** JC-02 (#84): == against equals for strings and boxed integers, answered by the real JVM. */
test('Integer cache: 127 shares one object, 128 does not', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/string-pool-integer-cache')
  await expect(page.getByRole('heading', { level: 1, name: 'String Pool & Integer Cache Lab' })).toBeVisible()
  await page.getByRole('list', { name: 'Scenario list' }).getByRole('button', { name: 'Integer cache: 127 vs. 128' }).click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Results' }).getByLabel('Unexpected outcome')).toHaveCount(0)
  const timeline = page.getByRole('list', { name: 'Trace events' })
  await expect(timeline).toContainText('200 POST /api/v1/labs/java-core/identity/integer-128')

  // The lab opens on the memory tab and follows the last event: the 128 comparison.
  const results = page.getByLabel('Comparison results')
  await expect(results).toContainText('left == rightfalse')
  await expect(results).toContainText('left.equals(right)true')
  await expect(page.getByLabel('Stack and heap at the selected event')).toContainText('Integer')
  expect(errors).toEqual([])
})
