import { expect, test } from '@playwright/test'

/** SEC-04 (#152): five tokens decided by a real NimbusJwtDecoder, shown as a scenario matrix. */
test('the security playground shows the real JWT decoder decisions', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/security-playground')
  await page
    .getByRole('list', { name: 'Scenario list' })
    .getByRole('button', { name: 'jwt: five tokens, one real NimbusJwtDecoder decides' })
    .click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Results' }).getByLabel('Unexpected outcome')).toHaveCount(0)
  await expect(page.getByRole('list', { name: 'Trace events' })).toContainText('/api/v1/labs/security/playground/jwt')
  // The lab opens on the matrix tab: expected, observed and match for each token.
  const matrix = page.getByRole('table', { name: 'JWT decoder decisions' })
  await expect(matrix.getByRole('rowheader', { name: 'Unsigned token' })).toBeVisible()
  await expect(matrix).toContainText('Denied')

  await page.getByRole('tab', { name: 'Calculations' }).click()
  await expect(page.getByRole('list', { name: 'Values the JVM computed at the selected event' })).toContainText(
    'Token with wrong issuer',
  )
  expect(errors).toEqual([])
})
