/**
 * Type-safe translation keys (issue #33): `t('lab.timeline.title')` is checked against the English
 * catalogs at compile time — a missing key fails `tsc`. The parity test keeps `tr` in sync.
 */
import type common from './locales/en/common.json'
import type home from './locales/en/home.json'
import type lab from './locales/en/lab.json'
import type moduleNs from './locales/en/module.json'

declare module 'i18next' {
  interface CustomTypeOptions {
    defaultNS: 'common'
    resources: {
      common: typeof common
      home: typeof home
      lab: typeof lab
      module: typeof moduleNs
    }
  }
}
