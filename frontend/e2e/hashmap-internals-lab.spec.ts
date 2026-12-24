import { expect, test } from '@playwright/test'

/** CO-01 (#91): the modelled HashMap doubles from 16 to 32 buckets on the 13th put and splits its chains. */
test('resize doubles the table and moves the high-bit entries', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/hashmap-internals')
  await expect(page.getByRole('heading', { level: 1, name: 'HashMap Internals Lab' })).toBeVisible()
  await page.getByRole('list', { name: 'Scenario list' }).getByRole('button', { name: 'Resize doubles the table' }).click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Results' }).getByLabel('Unexpected outcome')).toHaveCount(0)
  const timeline = page.getByRole('list', { name: 'Trace events' })
  await expect(timeline).toContainText('200 POST /api/v1/labs/collections/hashmap/resize')

  // The lab opens on the buckets tab; the last event is the real HashMap check, so the view keeps the last put.
  const buckets = page.getByRole('list', { name: 'Buckets of the modelled HashMap' })
  await expect(buckets.getByRole('listitem')).toHaveCount(32)
  await expect(page.getByTestId('resize-banner')).toContainText('16 → 32')
  await expect(buckets.getByTestId('bucket-24').getByTestId('entry-24')).toContainText('moved')
  await expect(buckets.getByTestId('bucket-8').getByTestId('entry-8')).not.toContainText('moved')
  expect(errors).toEqual([])
})
