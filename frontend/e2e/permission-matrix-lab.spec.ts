import { expect, test } from '@playwright/test'

/** SEC-02 (#148): the real @PreAuthorize rules, evaluated per role, as a role × endpoint matrix. */
test('the permission matrix shows which role reaches which endpoint', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/permission-matrix')
  await page
    .getByRole('list', { name: 'Scenario list' })
    .getByRole('button', {
      name: 'endpoint-access: the real @PreAuthorize rules decide which role reaches which endpoint',
    })
    .click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Results' }).getByLabel('Unexpected outcome')).toHaveCount(0)
  await expect(page.getByRole('list', { name: 'Trace events' })).toContainText(
    '/api/v1/labs/security/permission-matrix/endpoint-access',
  )
  // The lab opens on the matrix tab, which keeps the last observed matrix while the final check is selected.
  const matrix = page.getByRole('table', { name: 'role × @PreAuthorize endpoint' })
  await expect(matrix).toContainText('DELETE /api/v1/products/{id}')
  await expect(matrix.getByRole('rowheader', { name: 'GUEST' })).toBeVisible()
  await expect(matrix).toContainText('Denied')

  await page.getByRole('tab', { name: 'Calculations' }).click()
  await expect(page.getByRole('list', { name: 'Values the JVM computed at the selected event' })).toContainText(
    'rows changed by this request',
  )
  expect(errors).toEqual([])
})
