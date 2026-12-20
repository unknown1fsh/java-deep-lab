import { execFileSync } from 'node:child_process'
import { fileURLToPath } from 'node:url'
import { expect, test } from '@playwright/test'

const assets = fileURLToPath(new URL('../../docs/images/', import.meta.url))
const backend = 'http://localhost:8080'

test.skip(process.env.JDL_CAPTURE_README !== '1', 'Opt-in recording for the README')

for (const lang of ['en', 'tr'] as const) {
  test(`capture README in ${lang}`, async ({ browser, request }) => {
    test.setTimeout(120_000)
    const tr = lang === 'tr'
    const reset = async () => {
      const login = await request.post(`${backend}/api/v1/auth/demo-login`, { data: { username: 'admin' } })
      expect(login.ok()).toBeTruthy()
      const { accessToken } = (await login.json()) as { accessToken: string }
      const response = await request.post(`${backend}/api/v1/laboratories/product-crud/reset`, {
        headers: { Authorization: `Bearer ${accessToken}` },
      })
      expect(response.ok()).toBeTruthy()
    }

    await reset()
    const context = await browser.newContext({
      viewport: { width: 1360, height: 820 },
      recordVideo: { dir: 'test-results/readme-video', size: { width: 1360, height: 820 } },
    })
    const page = await context.newPage()
    const video = page.video()!
    const openLab = async () => {
      await page.goto(`http://127.0.0.1:5173/?lang=${lang}`)
      await page.getByRole('link', { name: tr ? /İlk laboratuvar: Product CRUD Lab/ : /First lab: Product CRUD Lab/ }).click()
      await expect(page.getByRole('heading', { level: 1, name: 'Product CRUD Lab' })).toBeVisible()
    }
    const run = async (title: string, status: string) => {
      await page
        .getByRole('list', { name: tr ? 'Senaryo listesi' : 'Scenario list' })
        .getByRole('button', { name: title, exact: true })
        .click()
      await page.getByRole('button', { name: tr ? /Senaryoyu çalıştır/ : /Run scenario/ }).click()
      await expect(page.getByRole('list', { name: tr ? 'Sonuçlar' : 'Results' })).toContainText(status)
    }

    await openLab()
    // Warm the editor and browser before marking the start of the exported clip.
    await page.waitForTimeout(800)
    const start = Date.now()
    await run(tr ? 'PATCH: kısmi güncelleme + dirty checking' : 'PATCH: partial update and dirty checking', '200')
    await page.waitForTimeout(2500)
    await page.getByRole('tab', { name: 'SQL', exact: true }).click()
    await expect(page.getByRole('tabpanel')).toContainText('UPDATE product')
    await page.screenshot({ path: `${assets}/patch-${lang}.png` })
    await page.waitForTimeout(3500)
    await page.getByRole('button', { name: tr ? 'Başa dön' : 'Back to start', exact: true }).click()
    await page.getByRole('button', { name: tr ? 'Oynat (Space)' : 'Play (Space)', exact: true }).click()
    await page.waitForTimeout(Math.max(0, 19_000 - (Date.now() - start)))
    await context.close()
    const recording = await video.path()
    // Use the last 19 seconds to omit the initial Vite load and landing page.
    execFileSync('ffmpeg', [
      '-hide_banner',
      '-loglevel',
      'error',
      '-y',
      '-sseof',
      '-19',
      '-i',
      recording,
      '-vf',
      'fps=6,scale=840:-1:flags=lanczos,split[a][b];[a]palettegen=max_colors=80[p];[b][p]paletteuse=dither=bayer',
      '-loop',
      '0',
      `${assets}/demo-${lang}.gif`,
    ])

    const stills = await browser.newContext({ viewport: { width: 1360, height: 820 } })
    try {
      await reset()
      const still = await stills.newPage()
      await still.goto(`http://127.0.0.1:5173/?lang=${lang}`)
      await still.getByRole('link', { name: tr ? /İlk laboratuvar: Product CRUD Lab/ : /First lab: Product CRUD Lab/ }).click()
      for (const [id, title, status] of [
        ['forbidden', tr ? 'Yetkisiz silme → 403' : 'Delete without permission (403 Forbidden)', '403'],
        [
          'rollback',
          tr ? 'Duplicate SKU → constraint violation + rollback' : 'Duplicate SKU (constraint violation and rollback)',
          '409',
        ],
      ]) {
        await still
          .getByRole('list', { name: tr ? 'Senaryo listesi' : 'Scenario list' })
          .getByRole('button', { name: title, exact: true })
          .click()
        await still.getByRole('button', { name: tr ? /Senaryoyu çalıştır/ : /Run scenario/ }).click()
        await expect(still.getByRole('list', { name: tr ? 'Sonuçlar' : 'Results' })).toContainText(status)
        await still.getByRole('tab', { name: 'SQL', exact: true }).click()
        await expect(still.getByRole('tabpanel')).toContainText(status === '409' ? 'INSERT product' : tr ? /SQL/i : 'No SQL')
        await still.screenshot({ path: `${assets}/${id}-${lang}.png` })
      }
    } finally {
      await stills.close()
    }
  })
}
