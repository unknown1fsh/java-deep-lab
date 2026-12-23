import js from '@eslint/js'
import prettier from 'eslint-config-prettier'
import jsxA11y from 'eslint-plugin-jsx-a11y'
import reactHooks from 'eslint-plugin-react-hooks'
import globals from 'globals'
import tseslint from 'typescript-eslint'

// Issue #8: frontend quality gate — ESLint (typescript-eslint, react-hooks, jsx-a11y) + Prettier
// (via eslint-config-prettier, which only turns off conflicting stylistic rules).
export default tseslint.config(
  { ignores: ['dist', 'node_modules', 'playwright-report', 'test-results', 'e2e-report', 'playwright-report-live'] },
  js.configs.recommended,
  ...tseslint.configs.recommended,
  reactHooks.configs.flat.recommended,
  jsxA11y.flatConfigs.recommended,
  prettier,
  {
    files: ['**/*.{ts,tsx}'],
    languageOptions: {
      ecmaVersion: 2024,
      sourceType: 'module',
      globals: { ...globals.browser, ...globals.es2024 },
    },
  },
  {
    // Vitest setup files and tests: jsdom globals.
    files: ['src/test/**', '**/*.test.{ts,tsx}', 'e2e/**', 'e2e-live/**'],
    languageOptions: { globals: { ...globals.node, ...globals.vitest } },
  },
  {
    // Existing findings that need real code changes (keyboard support, effect refactors) are deferred
    // to the accessibility audit (#13) and #41; they warn locally but do not fail CI.
    rules: {
      'react-hooks/set-state-in-effect': 'warn',
      'jsx-a11y/no-static-element-interactions': 'warn',
      'jsx-a11y/no-noninteractive-element-interactions': 'warn',
      'jsx-a11y/click-events-have-key-events': 'warn',
      'jsx-a11y/interactive-supports-focus': 'warn',
    },
  },
)
