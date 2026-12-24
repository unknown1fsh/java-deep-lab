import { expect, test } from '@playwright/test'

/** SPEC-01 (#118): a field outside the allowlist is rejected before any SQL runs. */
test('the allowlist rejects internalCost before any SQL runs', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/specifications')
  await page
    .getByRole('list', { name: 'Scenario list' })
    .getByRole('button', { name: 'The allowlist rejects internalCost before any SQL runs' })
    .click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Results' }).getByLabel('Unexpected outcome')).toHaveCount(0)
  await expect(page.getByRole('list', { name: 'Trace events' })).toContainText(
    '/api/v1/labs/database/specifications/rejected-field',
  )
  const calculations = page.getByRole('list', { name: 'Values the JVM computed at the selected event' })
  await expect(calculations).toContainText('internalCost')
  await expect(calculations).toContainText('SQL statements')
  expect(errors).toEqual([])
})
