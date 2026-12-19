/**
 * Contract between frontend types and the backend trace engine.
 *
 * contract/trace/fixtures/*.json are real exports produced by the backend; the backend's
 * TraceContractTest proves its records serialize to exactly these files. This test proves the
 * TypeScript types describe exactly the same JSON:
 *  - compile time: the specs below are typed from the TS interfaces, so changing a field's type in
 *    trace.ts without changing the spec fails `npm run typecheck`;
 *  - run time: every fixture object must have exactly the spec's fields with the spec's types, and
 *    the enum arrays must equal contract/trace/enums.json.
 *
 * After an intentional backend change: regenerate the fixtures
 * (python scripts/contract/generate-trace-fixtures.py), then update trace.ts and the specs here.
 */
import { describe, expect, it } from 'vitest'
import { EVENT_TYPES, LAYERS, OBSERVATION_TYPES, TRACE_STATUSES, type TraceEvent, type TraceSummary } from './trace'

// ---- field specs, typed from the TypeScript interfaces ----------------------------------------

type ValueSpec = 'string' | 'number' | 'boolean' | 'object' | { enum: readonly string[] }
type FieldSpec = ValueSpec | { nullable: ValueSpec }

type BaseSpec<T> = [T] extends [boolean]
  ? 'boolean'
  : [T] extends [number]
    ? 'number'
    : string extends T
      ? 'string'
      : [T] extends [string]
        ? { enum: readonly T[] }
        : [T] extends [Record<string, unknown>]
          ? 'object'
          : never // arrays and anything else are not part of the trace contract
type SpecOf<T> = null extends T ? { nullable: BaseSpec<Exclude<T, null>> } : BaseSpec<T>
/** Exactly one spec per field: a missing, extra or mistyped entry is a compile error. */
type ContractSpec<T> = { [K in keyof T]-?: SpecOf<T[K]> }

const TRACE_EVENT_SPEC: ContractSpec<TraceEvent> = {
  id: 'number',
  traceId: 'string',
  spanId: { nullable: 'string' },
  parentSpanId: { nullable: 'string' },
  sequence: 'number',
  labSessionId: { nullable: 'string' },
  laboratoryId: { nullable: 'string' },
  scenarioId: { nullable: 'string' },
  eventType: { enum: EVENT_TYPES },
  layer: { enum: LAYERS },
  title: 'string',
  className: { nullable: 'string' },
  methodName: { nullable: 'string' },
  timestamp: 'string',
  durationMicros: { nullable: 'number' },
  threadName: { nullable: 'string' },
  inputSummary: { nullable: 'string' },
  outputSummary: { nullable: 'string' },
  status: { enum: TRACE_STATUSES },
  annotation: { nullable: 'string' },
  transactionId: { nullable: 'string' },
  transactionStatus: { nullable: 'string' },
  sqlStatement: { nullable: 'string' },
  queryParameters: { nullable: 'string' },
  explanation: { nullable: 'string' },
  educationalNote: { nullable: 'string' },
  sourceReference: { nullable: 'string' },
  observationType: { enum: OBSERVATION_TYPES },
  data: { nullable: 'object' },
}

const TRACE_SUMMARY_SPEC: ContractSpec<TraceSummary> = {
  traceId: 'string',
  labSessionId: { nullable: 'string' },
  laboratoryId: { nullable: 'string' },
  scenarioId: { nullable: 'string' },
  httpMethod: 'string',
  path: 'string',
  httpStatus: { nullable: 'number' },
  durationMicros: { nullable: 'number' },
  eventCount: 'number',
  sqlCount: 'number',
  startedAt: 'string',
  completed: 'boolean',
}

// ---- runtime validation ------------------------------------------------------------------------

function matches(value: unknown, spec: ValueSpec): boolean {
  if (typeof spec === 'object') return typeof value === 'string' && spec.enum.includes(value)
  if (spec === 'object') return typeof value === 'object' && value !== null && !Array.isArray(value)
  return typeof value === spec
}

function describeValue(value: unknown) {
  return Array.isArray(value) ? 'array' : value === null ? 'null' : typeof value
}

/** Returns human-readable violations; empty when the object honours the spec exactly. */
function violations(obj: unknown, spec: Record<string, FieldSpec>, where: string): string[] {
  if (typeof obj !== 'object' || obj === null) return [`${where}: nesne değil`]
  const record = obj as Record<string, unknown>
  const errors: string[] = []
  for (const key of Object.keys(spec)) {
    if (!(key in record)) errors.push(`${where}: '${key}' alanı JSON'da yok`)
  }
  for (const [key, value] of Object.entries(record)) {
    const fieldSpec = spec[key]
    if (!fieldSpec) {
      errors.push(`${where}: '${key}' alanı TypeScript tipinde yok`)
      continue
    }
    const nullable = typeof fieldSpec === 'object' && 'nullable' in fieldSpec
    const valueSpec = nullable ? fieldSpec.nullable : fieldSpec
    if (value === null ? !nullable : !matches(value, valueSpec)) {
      errors.push(
        `${where}: '${key}' beklenen ${JSON.stringify(fieldSpec)}, gelen ${describeValue(value)} (${JSON.stringify(value)?.slice(0, 60)})`,
      )
    }
  }
  return errors
}

// ---- contract files ----------------------------------------------------------------------------

interface TraceExport {
  format: string
  summary: unknown
  events: unknown[]
}

const fixtures = Object.entries(
  import.meta.glob<TraceExport>('../../../contract/trace/fixtures/*.json', { eager: true, import: 'default' }),
).map(([path, data]) => [path.split('/').pop()!, data] as const)

const enums = Object.values(
  import.meta.glob<Record<string, string[]>>('../../../contract/trace/enums.json', { eager: true, import: 'default' }),
)[0]

describe('trace contract', () => {
  it('finds the shared contract files', () => {
    expect(fixtures.length).toBeGreaterThan(0)
    expect(enums).toBeDefined()
  })

  it.each(fixtures)('%s matches TraceSummary and TraceEvent exactly', (_name, data) => {
    expect(data.format).toBe('java-deep-lab-trace/v1')
    const errors = [
      ...violations(data.summary, TRACE_SUMMARY_SPEC, 'summary'),
      ...data.events.flatMap((event, i) => violations(event, TRACE_EVENT_SPEC, `events[${i}]`)),
    ]
    expect(errors).toEqual([])
  })

  it.each([
    ['eventType', EVENT_TYPES],
    ['layer', LAYERS],
    ['status', TRACE_STATUSES],
    ['observationType', OBSERVATION_TYPES],
  ] as const)('%s values equal contract/trace/enums.json', (key, values) => {
    expect([...values].sort()).toEqual([...enums[key]].sort())
  })
})
