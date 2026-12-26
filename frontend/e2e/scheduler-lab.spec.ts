import { expect, test } from '@playwright/test'

/** SCH-01 (#162): a real ThreadPoolTaskScheduler decides whether job B starts while job A holds a worker. */
test('the scheduler lab shows a long job blocking a one-thread scheduler', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/scheduler-control-center')
  await page.getByRole('list', { name: 'Scenario list' }).getByRole('button', { name: 'Block a one-thread scheduler' }).click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Results' }).getByLabel('Unexpected outcome')).toHaveCount(0)
  await expect(page.getByRole('list', { name: 'Trace events' })).toContainText('/api/v1/labs/scheduling/thread-pool')
  // The lab opens on the matrix tab: one row per pool size.
  const matrix = page.getByRole('table', { name: 'Second job start' })
  await expect(matrix.getByRole('columnheader', { name: 'B started while A held' })).toBeVisible()
  await expect(matrix.getByRole('rowheader')).toHaveCount(2)

  await page.getByRole('tab', { name: 'Calculations' }).click()
  await expect(
    page.getByRole('list', { name: 'Values the JVM computed at the selected event' }).getByRole('listitem'),
  ).toHaveCount(4)
  expect(errors).toEqual([])
})
