/**
 * Resolves scenario placeholders (see LaboratoryDefinition.ScenarioStep):
 *   {{param.name}}          → value of a scenario parameter
 *   {{stepN.body.a.b}}      → field from the JSON body of an earlier step's response (0-based)
 *   {{random}}              → short random upper-case token (unique SKUs etc.)
 * A string that is EXACTLY one placeholder is replaced with the typed value (number stays number);
 * placeholders embedded in longer strings are interpolated as text.
 *
 * Error messages are translated via the shared i18next instance (lab.json `placeholders.*`, issue #33).
 */
import { i18n } from '@/i18n'

export interface PlaceholderContext {
  params: Record<string, string>
  paramTypes?: Record<string, string>
  stepBodies: unknown[]
  random: string
}

const PLACEHOLDER = /\{\{\s*([^}]+?)\s*\}\}/g
const SINGLE_PLACEHOLDER = /^\{\{\s*([^}]+?)\s*\}\}$/

export class PlaceholderError extends Error {}

export function randomToken(length = 6): string {
  const alphabet = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789'
  const values = crypto.getRandomValues(new Uint32Array(length))
  return Array.from(values, (v) => alphabet[v % alphabet.length]).join('')
}

function lookup(expression: string, context: PlaceholderContext): unknown {
  if (expression === 'random') return context.random
  if (expression.startsWith('param.')) {
    const name = expression.slice('param.'.length)
    if (!(name in context.params)) throw new PlaceholderError(i18n.t('lab:placeholders.unknownParam', { name }))
    const raw = context.params[name]
    if (context.paramTypes?.[name] === 'number' && raw.trim() !== '' && !Number.isNaN(Number(raw))) {
      return Number(raw)
    }
    return raw
  }
  const stepMatch = /^step(\d+)\.body(?:\.(.+))?$/.exec(expression)
  if (stepMatch) {
    const index = Number(stepMatch[1])
    if (index >= context.stepBodies.length) {
      throw new PlaceholderError(i18n.t('lab:placeholders.stepNotRun', { index }))
    }
    let value: unknown = context.stepBodies[index]
    for (const key of stepMatch[2]?.split('.') ?? []) {
      if (value === null || typeof value !== 'object' || !(key in (value as Record<string, unknown>))) {
        throw new PlaceholderError(i18n.t('lab:placeholders.fieldMissing', { index, field: stepMatch[2] }))
      }
      value = (value as Record<string, unknown>)[key]
    }
    return value
  }
  throw new PlaceholderError(i18n.t('lab:placeholders.unsupported', { expression: `{{${expression}}}` }))
}

export function resolveString(text: string, context: PlaceholderContext): unknown {
  const single = SINGLE_PLACEHOLDER.exec(text)
  if (single) return lookup(single[1], context)
  return text.replace(PLACEHOLDER, (_, expression: string) => String(lookup(expression, context)))
}

export function resolveValue(value: unknown, context: PlaceholderContext): unknown {
  if (typeof value === 'string') return resolveString(value, context)
  if (Array.isArray(value)) return value.map((item) => resolveValue(item, context))
  if (value !== null && typeof value === 'object') {
    return Object.fromEntries(
      Object.entries(value as Record<string, unknown>).map(([key, item]) => [key, resolveValue(item, context)]),
    )
  }
  return value
}

/** Paths are always text; URL-encode each interpolated value. */
export function resolvePath(path: string, context: PlaceholderContext): string {
  return path.replace(PLACEHOLDER, (_, expression: string) => encodeURIComponent(String(lookup(expression, context))))
}
