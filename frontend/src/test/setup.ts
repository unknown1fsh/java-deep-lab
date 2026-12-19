import '@testing-library/jest-dom/vitest'
import { cleanup } from '@testing-library/react'
import { afterEach } from 'vitest'
// Initializes i18next (default English) so useTranslation works in tests (issue #33).
import '@/i18n'

// Vitest runs without `globals`, so Testing Library cannot register its automatic cleanup:
// unmount every render after each test to keep tests isolated.
afterEach(() => cleanup())
