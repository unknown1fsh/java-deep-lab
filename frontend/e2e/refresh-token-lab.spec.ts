import { expect, test } from '@playwright/test'

/** SEC-01 (#146): replaying a rotated refresh token is treated as theft and revokes the whole token family. */
test('replaying a rotated refresh token revokes the token family', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/refresh-token')
  await page
    .getByRole('list', { name: 'Scenario list' })
    .getByRole('button', {
      name: 'reuse-detection: replaying an already rotated refresh token revokes the whole token family',
    })
    .click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Results' }).getByLabel('Unexpected outcome')).toHaveCount(0)
  await expect(page.getByRole('list', { name: 'Trace events' })).toContainText(
    '/api/v1/labs/security/refresh-token/reuse-detection',
  )
  const calculations = page.getByRole('list', { name: 'Values the JVM computed at the selected event' })
  await expect(calculations).toContainText('REUSE_DETECTED')
  await expect(calculations).toContainText('rows left by this request')
  expect(errors).toEqual([])
})
