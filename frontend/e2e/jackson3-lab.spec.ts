import { expect, test } from '@playwright/test'

/** NEW-05 (#144): Jackson 3 writes java.time values as ISO-8601 strings where Jackson 2 wrote timestamps. */
test('Jackson 3 writes dates as ISO-8601 strings by default', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/jackson3')
  await page
    .getByRole('list', { name: 'Scenario list' })
    .getByRole('button', {
      name: 'dates: Jackson 3 writes java.time values as ISO-8601 strings, Jackson 2 wrote numeric timestamps',
    })
    .click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Results' }).getByLabel('Unexpected outcome')).toHaveCount(0)
  await expect(page.getByRole('list', { name: 'Trace events' })).toContainText('/api/v1/labs/spring-core/jackson/dates')
  const calculations = page.getByRole('list', { name: 'Values the JVM computed at the selected event' })
  await expect(calculations).toContainText('WRITE_DATES_AS_TIMESTAMPS plain')
  await expect(calculations).toContainText('2026-03-15T10:30:00Z')
  expect(errors).toEqual([])
})
