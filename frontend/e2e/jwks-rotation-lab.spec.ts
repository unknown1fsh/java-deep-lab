import { expect, test } from '@playwright/test'

/** SEC-08 (#160): old and new tokens decided by a real NimbusJwtDecoder while the signing key rotates. */
test('the JWKS lab shows that a key overlap keeps the old token valid', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/jwks-rotation')
  await page.getByRole('list', { name: 'Scenario list' }).getByRole('button', { name: 'Rotate keys with an overlap' }).click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Results' }).getByLabel('Unexpected outcome')).toHaveCount(0)
  await expect(page.getByRole('list', { name: 'Trace events' })).toContainText('/api/v1/labs/security/jwks/rotation')
  // The lab opens on the matrix tab: one row per rotation phase, one column per token.
  const matrix = page.getByRole('table', { name: 'Key rotation decisions' })
  await expect(matrix.getByRole('row', { name: /Overlap \(K1 \+ K2\)/ })).not.toContainText('Denied')
  await expect(matrix.getByRole('row', { name: /Hard switch \(K2 only\)/ })).toContainText('Denied')

  await page.getByRole('tab', { name: 'Calculations' }).click()
  await expect(page.getByRole('list', { name: 'Values the JVM computed at the selected event' })).toContainText(
    'K1 token still unexpired',
  )
  expect(errors).toEqual([])
})
