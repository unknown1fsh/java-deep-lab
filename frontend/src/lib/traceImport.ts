import { EVENT_TYPES, LAYERS, OBSERVATION_TYPES, TRACE_STATUSES, type TraceEvent } from '@/types/trace'

/**
 * Import of exported trace files (TE-02). An export is what `GET /api/v1/traces/{id}/export`
 * produces: `{ format, summary, events }`. Validation happens here, before anything touches the
 * trace store, so a malformed file can never pollute the timeline.
 */

/** Must stay in sync with TraceController's export format string. */
export const TRACE_EXPORT_FORMAT = 'java-deep-lab-trace/v1'

/** i18n keys (lab namespace); the player renders them with t(error.key, error.params). */
export type TraceImportErrorKey =
  | 'importErrors.notJson'
  | 'importErrors.notTrace'
  | 'importErrors.noEvents'
  | 'importErrors.invalidEvent'
  | 'importErrors.traceMismatch'

export class TraceImportError extends Error {
  constructor(
    readonly key: TraceImportErrorKey,
    readonly params: Record<string, string | number> = {},
  ) {
    super(key)
  }
}

export interface ImportedTrace {
  traceId: string
  events: TraceEvent[]
}

const NULLABLE_STRINGS = [
  'spanId',
  'parentSpanId',
  'labSessionId',
  'laboratoryId',
  'scenarioId',
  'className',
  'methodName',
  'threadName',
  'inputSummary',
  'outputSummary',
  'annotation',
  'transactionId',
  'transactionStatus',
  'sqlStatement',
  'queryParameters',
  'explanation',
  'educationalNote',
  'sourceReference',
] as const

const NULLABLE_NUMBERS = ['durationMicros'] as const

/** Parses and validates an export file; throws {@link TraceImportError} with an i18n key on failure. */
export function parseImportedTrace(text: string): ImportedTrace {
  const parsed = parseJson(text)
  if (typeof parsed !== 'object' || parsed === null || Array.isArray(parsed)) {
    throw new TraceImportError('importErrors.notTrace')
  }
  const record = parsed as Record<string, unknown>
  if (record.format !== TRACE_EXPORT_FORMAT) {
    throw new TraceImportError('importErrors.notTrace', { format: String(record.format ?? '') })
  }
  if (!Array.isArray(record.events) || record.events.length === 0) {
    throw new TraceImportError('importErrors.noEvents')
  }

  const events = record.events.map((raw, index) => validateEvent(raw, index))
  const traceId = events[0].traceId
  if (events.some((event) => event.traceId !== traceId)) {
    throw new TraceImportError('importErrors.traceMismatch')
  }
  return { traceId, events }
}

function parseJson(text: string): unknown {
  try {
    return JSON.parse(text)
  } catch {
    throw new TraceImportError('importErrors.notJson')
  }
}

/**
 * Checks the fields the workspace actually renders. Unknown extra fields are ignored (forward
 * compatibility); a missing or mistyped required field is a hard error naming the field.
 */
function validateEvent(raw: unknown, index: number): TraceEvent {
  if (typeof raw !== 'object' || raw === null || Array.isArray(raw)) {
    throw new TraceImportError('importErrors.invalidEvent', { index: index + 1, field: 'event' })
  }
  const event = raw as Record<string, unknown>
  const invalid = (field: string): TraceImportError =>
    new TraceImportError('importErrors.invalidEvent', { index: index + 1, field })

  if (typeof event.id !== 'number') throw invalid('id')
  if (typeof event.traceId !== 'string' || event.traceId.length === 0) throw invalid('traceId')
  if (typeof event.sequence !== 'number') throw invalid('sequence')
  if (typeof event.title !== 'string' || event.title.length === 0) throw invalid('title')
  if (typeof event.timestamp !== 'string' || event.timestamp.length === 0) throw invalid('timestamp')

  const enumFields: [string, readonly string[]][] = [
    ['eventType', EVENT_TYPES],
    ['layer', LAYERS],
    ['status', TRACE_STATUSES],
    ['observationType', OBSERVATION_TYPES],
  ]
  for (const [field, allowed] of enumFields) {
    if (typeof event[field] !== 'string' || !allowed.includes(event[field] as string)) throw invalid(field)
  }

  for (const field of NULLABLE_STRINGS) {
    if (event[field] != null && typeof event[field] !== 'string') throw invalid(field)
  }
  for (const field of NULLABLE_NUMBERS) {
    if (event[field] != null && typeof event[field] !== 'number') throw invalid(field)
  }
  if (event.data != null && (typeof event.data !== 'object' || Array.isArray(event.data))) throw invalid('data')

  // The required fields are verified above; the cast only widens the optional ones the UI treats
  // as "null or absent" anyway.
  return raw as TraceEvent
}
