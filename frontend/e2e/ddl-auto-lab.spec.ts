import { expect, test } from '@playwright/test'

/** NEW-03 (#140): ddl-auto=update changes the schema behind Flyway's back, so a later migration fails with 42701. */
test('a Flyway migration collides with the column ddl-auto=update already added', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/ddl-auto')
  await page
    .getByRole('list', { name: 'Scenario list' })
    .getByRole('button', {
      name: 'flyway-conflict: update adds nickname, then a Flyway migration adding the same column fails with SQLSTATE 42701',
    })
    .click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Results' }).getByLabel('Unexpected outcome')).toHaveCount(0)
  await expect(page.getByRole('list', { name: 'Trace events' })).toContainText('/api/v1/labs/database/ddl-auto/flyway-conflict')
  const calculations = page.getByRole('list', { name: 'Values the JVM computed at the selected event' })
  await expect(calculations).toContainText('42701')
  await expect(calculations).toContainText('schema unchanged after request')
  expect(errors).toEqual([])
})
