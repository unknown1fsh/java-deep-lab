import { expect, test } from '@playwright/test'

/** SC-01 (#106): the lab reads the real running ApplicationContext and draws its bean dependency graph. */
test('the real application context is drawn as a bean graph with the race controller edge', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/bean-graph')
  await page
    .getByRole('list', { name: 'Scenario list' })
    .getByRole('button', { name: 'The real application context as a graph' })
    .click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Trace events' })).toContainText(
    '/api/v1/labs/spring-core/beans/application-graph',
  )

  // The lab opens on the beans tab, which keeps the last observed graph while the final check is selected.
  await expect(page.getByTestId('bean-graph-nodes')).not.toHaveText('0')
  await expect(page.getByTestId('bean-node-raceController')).toBeVisible()
  await expect(page.getByTestId('bean-node-raceController')).toHaveAttribute('data-type', 'CONTROLLER')
  await expect(page.locator('[data-testid^="bean-node-"]', { hasText: /security|identity/i })).toHaveCount(0)
  await expect(page.getByRole('table', { name: 'Bean dependencies by bean' })).toBeAttached()
  expect(errors).toEqual([])
})
