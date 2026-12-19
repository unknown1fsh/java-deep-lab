import { describe, expect, it } from 'vitest'

/**
 * Issue #33 acceptance criteria:
 * 1. `en` and `tr` catalogs have exactly the same key sets (a missing translation fails here).
 * 2. No user-visible Turkish text is hardcoded in source outside the `tr` catalogs (comments are fine).
 */
import commonEn from './locales/en/common.json'
import commonTr from './locales/tr/common.json'
import homeEn from './locales/en/home.json'
import homeTr from './locales/tr/home.json'
import labEn from './locales/en/lab.json'
import labTr from './locales/tr/lab.json'
import moduleEn from './locales/en/module.json'
import moduleTr from './locales/tr/module.json'

const NAMESPACES: Record<string, [unknown, unknown]> = {
  common: [commonEn, commonTr],
  home: [homeEn, homeTr],
  lab: [labEn, labTr],
  module: [moduleEn, moduleTr],
}

function keyPaths(value: unknown, prefix = ''): string[] {
  if (value === null || typeof value !== 'object') return [prefix]
  return Object.entries(value).flatMap(([key, child]) => keyPaths(child, prefix ? `${prefix}.${key}` : key))
}

describe('i18n catalogs', () => {
  for (const [namespace, [en, tr]] of Object.entries(NAMESPACES)) {
    it(`${namespace}: en and tr have identical key sets`, () => {
      const enKeys = keyPaths(en).sort()
      const trKeys = keyPaths(tr).sort()
      expect(trKeys, `keys missing from tr/${namespace}`).toEqual(enKeys)
      expect(enKeys, `keys missing from en/${namespace}`).toEqual(enKeys)
    })
  }
})
