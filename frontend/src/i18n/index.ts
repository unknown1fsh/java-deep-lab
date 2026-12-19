/**
 * i18n core (issue #33). Default language is English; Turkish is a first-class second language.
 *
 * Language resolution: default `en` → stored preference (localStorage) → `?lang=` URL parameter
 * (highest priority, so a `?lang=tr` link always works). The choice is persisted and `<html lang>`
 * stays in sync for screen readers. Adding a language = one folder under `locales/` plus an entry
 * in SUPPORTED_LANGUAGES.
 */
import i18n from 'i18next'
import { initReactI18next } from 'react-i18next'

import commonEn from './locales/en/common.json'
import homeEn from './locales/en/home.json'
import labEn from './locales/en/lab.json'
import moduleEn from './locales/en/module.json'
import commonTr from './locales/tr/common.json'
import homeTr from './locales/tr/home.json'
import labTr from './locales/tr/lab.json'
import moduleTr from './locales/tr/module.json'

export const SUPPORTED_LANGUAGES = ['en', 'tr'] as const
export type Language = (typeof SUPPORTED_LANGUAGES)[number]
export const DEFAULT_LANGUAGE: Language = 'en'

const STORAGE_KEY = 'jdl-lang'
const URL_PARAM = 'lang'

export function isLanguage(value: string | null | undefined): value is Language {
  return !!value && (SUPPORTED_LANGUAGES as readonly string[]).includes(value)
}

/** Default English → stored preference → `?lang=` URL parameter (highest priority). */
function initialLanguage(): Language {
  const fromUrl = new URLSearchParams(window.location.search).get(URL_PARAM)
  if (isLanguage(fromUrl)) return fromUrl
  const stored = window.localStorage.getItem(STORAGE_KEY)
  if (isLanguage(stored)) return stored
  return DEFAULT_LANGUAGE
}

export function changeLanguage(language: Language): void {
  void i18n.changeLanguage(language)
}

/** The shared i18next instance (tests switch languages with it). */
export { i18n }

void i18n.use(initReactI18next).init({
  resources: {
    en: { common: commonEn, home: homeEn, lab: labEn, module: moduleEn },
    tr: { common: commonTr, home: homeTr, lab: labTr, module: moduleTr },
  },
  lng: initialLanguage(),
  fallbackLng: DEFAULT_LANGUAGE,
  defaultNS: 'common',
  interpolation: { escapeValue: false }, // React already escapes interpolated values
  returnNull: false,
})

// Persist the choice and keep <html lang> in sync (screen readers pronounce the right language).
i18n.on('languageChanged', (language) => {
  if (!isLanguage(language)) return
  window.localStorage.setItem(STORAGE_KEY, language)
  document.documentElement.lang = language
  // The ?lang= parameter is a one-shot entry point (shareable links); strip it so the stored
  // preference rules afterwards.
  const url = new URL(window.location.href)
  if (url.searchParams.get(URL_PARAM) === language) {
    url.searchParams.delete(URL_PARAM)
    window.history.replaceState(null, '', url)
  }
})
