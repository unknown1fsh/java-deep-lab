import { expect, test } from '@playwright/test'

/** JC-01 (#79): the first Java Core lab runs without login and draws the stack and the heap of a real call. */
test('swap() does not swap: the memory view shows copied references and an unchanged caller', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/pass-by-value')
  await expect(page.getByRole('heading', { level: 1, name: 'Pass-by-Value Lab' })).toBeVisible()
  await page.getByRole('list', { name: 'Scenario list' }).getByRole('button', { name: 'swap() does not swap' }).click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  const results = page.getByRole('list', { name: 'Results' })
  await expect(results.getByLabel('Unexpected outcome')).toHaveCount(0)
  const timeline = page.getByRole('list', { name: 'Trace events' })
  await expect(timeline).toContainText('200 POST /api/v1/labs/java-core/pass-by-value/swap')

  // The lab opens on the memory tab. Selecting swap()'s exit shows both frames.
  await timeline.getByRole('button', { name: /swap\(x, y\) returns/ }).click()
  const memory = page.getByLabel('Stack and heap at the selected event')
  await expect(memory.getByTestId('frame-caller')).toContainText('a')
  await expect(memory.getByTestId('frame-swap(x, y)')).toContainText('x')
  await expect(memory).toContainText('"Ada"')
  await expect(memory).toContainText('"Linus"')
  expect(errors).toEqual([])
})
