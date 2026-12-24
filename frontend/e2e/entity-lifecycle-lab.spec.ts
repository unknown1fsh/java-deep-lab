import { expect, test } from '@playwright/test'

/** JPA-01 (#114): a detached change is lost until merge; the state diagram shows the steps on PostgreSQL. */
test('a detached change is lost until merge, drawn on the lifecycle state diagram', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/entity-lifecycle')
  await page
    .getByRole('list', { name: 'Scenario list' })
    .getByRole('button', { name: 'A detached change is lost until merge' })
    .click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Trace events' })).toContainText('/api/v1/labs/database/lifecycle/detach-merge')

  // The lab opens on the lifecycle tab, which keeps the last observed step while the final check is selected.
  const steps = page.getByRole('list', { name: 'Lifecycle steps' })
  await expect(steps).toContainText('DETACHED')
  await expect(steps).toContainText('merge')
  await expect(page.locator('[data-testid^="lifecycle-state-"][data-current="true"]')).toHaveCount(1)
  expect(errors).toEqual([])
})
