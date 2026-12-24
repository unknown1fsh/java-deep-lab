import { expect, test } from '@playwright/test'

/** MAP-01 (#110): updateEntity copies a null field over the entity, patchEntity keeps the old value. */
test('updateEntity copies null and patchEntity keeps the value, with the generated mapper source', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/mapstruct-generated')
  await page
    .getByRole('list', { name: 'Scenario list' })
    .getByRole('button', { name: 'updateEntity copies null, patchEntity keeps the value' })
    .click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Results' }).getByLabel('Unexpected outcome')).toHaveCount(0)
  await expect(page.getByRole('list', { name: 'Trace events' })).toContainText('/api/v1/labs/spring-core/mapping/update-vs-patch')
  const calculations = page.getByRole('list', { name: 'Values the JVM computed at the selected event' })
  await expect(calculations).toContainText('description after updateEntity')
  await expect(calculations).toContainText('description after patchEntity')
  expect(errors).toEqual([])
})
