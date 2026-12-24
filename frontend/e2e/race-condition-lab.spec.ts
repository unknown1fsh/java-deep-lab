import { expect, test } from '@playwright/test'

/** CC-01 (#101): a barrier makes both threads read 0 before either writes, so one increment is lost every run. */
test('the barrier-forced race loses exactly one update and the timeline marks it', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/race-condition')
  await page
    .getByRole('list', { name: 'Scenario list' })
    .getByRole('button', { name: 'Both threads read 0 before either writes' })
    .click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Trace events' })).toContainText('/api/v1/labs/concurrency/race/lost-update')

  // The lab opens on the threads tab, which keeps the last observed timeline while the final check is selected.
  await expect(page.getByRole('table', { name: 'Thread interleaving timeline by sequence and lane' })).toBeVisible()
  await expect(page.getByTestId('threads-expected')).toHaveText('2')
  await expect(page.getByTestId('threads-actual')).toHaveText('1')
  await expect(page.getByTestId('threads-race-banner')).toBeVisible()
  await expect(page.getByText('lost update').first()).toBeVisible()
  expect(errors).toEqual([])
})
