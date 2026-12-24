import { expect, test } from '@playwright/test'

/** VAL-01 (#112): a class-level constraint sees both dates and reports the reversed range on checkOut. */
test('a class-level constraint catches a reversed date range on checkOut', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/custom-validation')
  await page
    .getByRole('list', { name: 'Scenario list' })
    .getByRole('button', { name: 'A class-level constraint catches the date range' })
    .click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Results' }).getByLabel('Unexpected outcome')).toHaveCount(0)
  await expect(page.getByRole('list', { name: 'Trace events' })).toContainText(
    '/api/v1/labs/spring-core/validation/cross-field-dates',
  )
  const calculations = page.getByRole('list', { name: 'Values the JVM computed at the selected event' })
  await expect(calculations).toContainText('checkOut')
  await expect(calculations).toContainText('ValidDateRange')
  expect(errors).toEqual([])
})
