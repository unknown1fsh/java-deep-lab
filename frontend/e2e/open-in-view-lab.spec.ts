import { expect, test } from '@playwright/test'

/** NEW-02 (#138): with OSIV on, rendering 10 orders hides an N+1 of 10 SELECT statements in the view phase. */
test('OSIV on hides an N+1 in the view phase', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/open-in-view')
  await page
    .getByRole('list', { name: 'Scenario list' })
    .getByRole('button', { name: 'OSIV on with 10 orders: the view hides an N+1 of 10 SELECT statements' })
    .click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Results' }).getByLabel('Unexpected outcome')).toHaveCount(0)
  await expect(page.getByRole('list', { name: 'Trace events' })).toContainText('/api/v1/labs/database/open-in-view/osiv-on-list')
  const calculations = page.getByRole('list', { name: 'Values the JVM computed at the selected event' })
  await expect(calculations).toContainText('view SQL')
  await expect(calculations).toContainText('EntityManager left bound')
  expect(errors).toEqual([])
})
