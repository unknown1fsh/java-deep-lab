import { expect, test } from '@playwright/test'

/** JC-04 (#88): equals and hashCode in a real HashSet, computed by the JVM. */
test('equals without hashCode keeps both copies in a HashSet', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/equals-hashcode')
  await expect(page.getByRole('heading', { level: 1, name: 'equals & hashCode Lab' })).toBeVisible()
  await page.getByRole('list', { name: 'Scenario list' }).getByRole('button', { name: 'equals without hashCode' }).click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Results' }).getByLabel('Unexpected outcome')).toHaveCount(0)
  const timeline = page.getByRole('list', { name: 'Trace events' })
  await expect(timeline).toContainText('200 POST /api/v1/labs/java-core/equality/equals-only')

  // The lab opens on the calculations tab and follows the last event: the equality note.
  const calculations = page.getByRole('list', { name: 'Values the JVM computed at the selected event' })
  await expect(calculations.getByTestId('calc-0')).toContainText('matches')
  await expect(calculations.getByTestId('calc-1')).toContainText('differs')
  expect(errors).toEqual([])
})
