import { expect, test } from '@playwright/test'

/** MJ-02 (#97): a Java 21 switch with record patterns and when guards classifies sealed shapes on any JVM. */
test('record patterns with when guards classify every sealed shape', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/java-features')
  await expect(page.getByRole('heading', { level: 1, name: /Java 21.25 Features Lab/ })).toBeVisible()
  await page
    .getByRole('list', { name: 'Scenario list' })
    .getByRole('button', { name: 'Sealed shapes with record patterns' })
    .click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Results' }).getByLabel('Unexpected outcome')).toHaveCount(0)
  await expect(page.getByRole('list', { name: 'Trace events' })).toContainText(
    '/api/v1/labs/modern-java/features/pattern-matching',
  )

  const calculations = page.getByRole('list', { name: 'Values the JVM computed at the selected event' })
  await expect(calculations).toContainText('large circle')
  await expect(calculations).toContainText('square rectangle 4')
  expect(errors).toEqual([])
})
