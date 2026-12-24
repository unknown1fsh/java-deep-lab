import { expect, test } from '@playwright/test'

/** MJ-01 (#95): limit(2) stops the real stream after the second even number, so 5, 6, 7 and 8 are never pulled. */
test('limit(2) short-circuits and leaves four elements untouched', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/stream-pipeline')
  await expect(page.getByRole('heading', { level: 1, name: 'Stream Pipeline Lab' })).toBeVisible()
  await page.getByRole('list', { name: 'Scenario list' }).getByRole('button', { name: 'Short-circuiting stops the pull' }).click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Results' }).getByLabel('Unexpected outcome')).toHaveCount(0)
  await expect(page.getByRole('list', { name: 'Trace events' })).toContainText(
    '/api/v1/labs/modern-java/stream/short-circuit-limit',
  )

  // The lab opens on the pipeline tab, which keeps the last observed pipeline while the final check is selected.
  const grid = page.getByRole('table', { name: 'Stream pipeline execution by element and stage' })
  await expect(grid).toBeVisible()
  await expect(page.getByTestId('pipeline-result')).toHaveText('[20, 40]')
  await expect(page.getByTestId('pipeline-untouched')).toHaveText('4')
  // Element 2 (index 1) passed the filter; element 5 (index 4) was never pulled.
  await expect(page.getByTestId('pipeline-cell-1-1')).toContainText('#2')
  await expect(page.getByTestId('pipeline-cell-4-1')).toContainText('not reached')
  expect(errors).toEqual([])
})
