import { readFileSync, readdirSync, statSync } from 'node:fs'
import { join } from 'node:path'
import { describe, expect, it } from 'vitest'

/**
 * Issue #33 acceptance: no user-visible Turkish text stays hardcoded in source; the Turkish UI lives in
 * `src/i18n/locales/tr/**`. Comments may stay Turkish (teaching material); code and JSX may not.
 */
const SOURCE_ROOT = join(import.meta.dirname, '..')
const TURKISH = /[çğıöşüÇĞİÖŞÜ]/

function sourceFiles(dir: string): string[] {
  return readdirSync(dir).flatMap((name: string) => {
    if (name === 'i18n' || name.startsWith('.') || name.endsWith('.test.ts') || name.endsWith('.test.tsx')) return []
    const path = join(dir, name)
    const stats = statSync(path)
    if (stats.isDirectory()) return sourceFiles(path)
    return /\.(ts|tsx)$/.test(name) ? [path] : []
  })
}

/** Removes line and block comments so Turkish COMMENTS do not fail the scan. */
function stripComments(source: string): string {
  return source.replace(/\/\*[\s\S]*?\*\//g, '').replace(/(^|[^:])\/\/[^\n]*/g, '$1')
}

describe('source contains no hardcoded Turkish UI text', () => {
  it('every .ts/.tsx under src (except i18n and tests) is Turkish-free', () => {
    const offenders: string[] = []
    for (const file of sourceFiles(SOURCE_ROOT)) {
      const stripped = stripComments(readFileSync(file, 'utf8'))
      for (const [lineNumber, line] of stripped.split('\n').entries()) {
        if (TURKISH.test(line)) offenders.push(`${file.replace(/\\/g, '/')}:${lineNumber + 1}: ${line.trim()}`)
      }
    }
    expect(offenders, `Turkish text outside locales/tr — move it to the catalogs:\n${offenders.join('\n')}`).toEqual([])
  })
})
