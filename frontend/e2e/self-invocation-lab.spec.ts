import { expect, test } from '@playwright/test'

/** AOP-01 (#108): this.inner() calls the target directly, so the @Audited advice never runs. */
test('a self-invoked method skips the advice but still executes', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/self-invocation')
  await page
    .getByRole('list', { name: 'Scenario list' })
    .getByRole('button', { name: 'this.inner() skips the advice' })
    .click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Results' }).getByLabel('Unexpected outcome')).toHaveCount(0)
  await expect(page.getByRole('list', { name: 'Trace events' })).toContainText('/api/v1/labs/spring-core/aop/self-invocation')
  const calculations = page.getByRole('list', { name: 'Values the JVM computed at the selected event' })
  await expect(calculations).toContainText('advice runs for this.inner()')
  await expect(calculations).toContainText('inner() still executed')
  expect(errors).toEqual([])
})

/** AOP-01 (#108): @Transactional on innerTx() opens a transaction only when the call goes through the proxy. */
test('a self-invoked @Transactional method opens no transaction', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))

  await page.goto('/labs/self-invocation')
  await page
    .getByRole('list', { name: 'Scenario list' })
    .getByRole('button', { name: '@Transactional on a self-invoked method opens no transaction' })
    .click()
  await page.getByRole('button', { name: /Run scenario/ }).click()

  await expect(page.getByRole('list', { name: 'Results' }).getByLabel('Unexpected outcome')).toHaveCount(0)
  await expect(page.getByRole('list', { name: 'Trace events' })).toContainText(
    '/api/v1/labs/spring-core/aop/transactional-self-invocation',
  )
  const calculations = page.getByRole('list', { name: 'Values the JVM computed at the selected event' })
  await expect(calculations).toContainText('transactions begun by outerTx()')
  await expect(calculations).toContainText('transactions begun by outerTxViaProxy()')
  expect(errors).toEqual([])
})
