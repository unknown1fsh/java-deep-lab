import { expect, test } from '@playwright/test'

/** SEC-05 (#154): five wrong passwords lock a lab-only account; a fake clock unlocks it. */
test('the lockout experiment locks the account and the clock unlocks it', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/rate-limit')
  await page
    .getByRole('list', { name: 'Scenario list' })
    .getByRole('button', { name: 'lockout: five wrong passwords lock the account, the clock unlocks it' })
    .click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Results' }).getByLabel('Unexpected outcome')).toHaveCount(0)
  await expect(page.getByRole('list', { name: 'Trace events' })).toContainText('/api/v1/labs/security/rate-limit/lockout')
  // The lab opens on the matrix tab: expected, observed and match for each attempt.
  const matrix = page.getByRole('table', { name: 'Account lockout decisions' })
  await expect(matrix.getByRole('rowheader', { name: 'Attempt 6, correct password during lockout' })).toBeVisible()
  await expect(matrix).toContainText('Denied')

  await page.getByRole('tab', { name: 'Calculations' }).click()
  await expect(page.getByRole('list', { name: 'Values the JVM computed at the selected event' })).toContainText(
    'Attempt 7, correct password after 15 min and 1 s',
  )
  expect(errors).toEqual([])
})
