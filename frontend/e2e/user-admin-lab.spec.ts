import { expect, test } from '@playwright/test'

/** SEC-03 (#150): ranked role rules, decided and audited by a real service on isolated lab tables. */
test('a MANAGER cannot grant ADMIN, and the audit records the denial', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/user-admin')
  await page
    .getByRole('list', { name: 'Scenario list' })
    .getByRole('button', {
      name: 'privilege-escalation: a MANAGER cannot grant ADMIN, not even to themselves',
    })
    .click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Results' }).getByLabel('Unexpected outcome')).toHaveCount(0)
  await expect(page.getByRole('list', { name: 'Trace events' })).toContainText(
    '/api/v1/labs/security/user-admin/privilege-escalation',
  )
  // The lab opens on the matrix tab, which keeps the last observed user × role matrix.
  const matrix = page.getByRole('table', { name: 'User roles after the experiment' })
  await expect(matrix.getByRole('rowheader', { name: 'bob' })).toBeVisible()
  await expect(matrix).toContainText('ADMIN')

  await page.getByRole('tab', { name: 'Calculations' }).click()
  await expect(page.getByRole('list', { name: 'Values the JVM computed at the selected event' })).toContainText(
    'rows left by this request',
  )
  expect(errors).toEqual([])
})
