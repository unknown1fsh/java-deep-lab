import '@testing-library/jest-dom/vitest'
import { cleanup } from '@testing-library/react'
import { afterEach } from 'vitest'

// Vitest runs without `globals`, so Testing Library cannot register its automatic cleanup:
// unmount every render after each test to keep tests isolated.
afterEach(() => cleanup())
