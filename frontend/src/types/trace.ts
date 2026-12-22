export const LAYERS = [
  'CONTAINER',
  'SERVLET',
  'SECURITY',
  'DISPATCHER',
  'CONTROLLER',
  'VALIDATION',
  'MAPPER',
  'SERVICE',
  'TRANSACTION',
  'REPOSITORY',
  'HIBERNATE',
  'JDBC',
  'POOL',
  'DATABASE',
  'SERIALIZATION',
] as const
export type Layer = (typeof LAYERS)[number]

// Enum values must match contract/trace/enums.json (checked by trace.contract.test.ts).
export const EVENT_TYPES = [
  'HTTP_REQUEST',
  'SECURITY',
  'HANDLER',
  'BODY_READ',
  'VALIDATION',
  'METHOD_ENTER',
  'METHOD_EXIT',
  'TX_BEGIN',
  'TX_COMMIT',
  'TX_ROLLBACK',
  'SQL',
  'JDBC',
  'ENTITY_EVENT',
  'SERIALIZATION',
  'EXCEPTION',
  'HTTP_RESPONSE',
  'NOTE',
] as const
export type EventType = (typeof EVENT_TYPES)[number]

export const TRACE_STATUSES = ['STARTED', 'SUCCESS', 'FAILED', 'INFO'] as const
export type TraceStatus = (typeof TRACE_STATUSES)[number]

export const OBSERVATION_TYPES = ['OBSERVED', 'INFERRED', 'SIMULATED'] as const
export type ObservationType = (typeof OBSERVATION_TYPES)[number]

/** Mirrors com.javadeeplab.trace.model.TraceEvent. */
export interface TraceEvent {
  id: number
  traceId: string
  spanId: string | null
  parentSpanId: string | null
  sequence: number
  labSessionId: string | null
  laboratoryId: string | null
  scenarioId: string | null
  eventType: EventType
  layer: Layer
  title: string
  className: string | null
  methodName: string | null
  timestamp: string
  durationMicros: number | null
  threadName: string | null
  inputSummary: string | null
  outputSummary: string | null
  status: TraceStatus
  annotation: string | null
  transactionId: string | null
  transactionStatus: string | null
  sqlStatement: string | null
  queryParameters: string | null // backend formats it, e.g. "[775.25, 3]"
  explanation: string | null
  educationalNote: string | null
  sourceReference: string | null
  observationType: ObservationType
  data: Record<string, unknown> | null
}

/** Mirrors com.javadeeplab.trace.model.TraceSummary. */
export interface TraceSummary {
  traceId: string
  labSessionId: string | null
  laboratoryId: string | null
  scenarioId: string | null
  httpMethod: string
  path: string
  httpStatus: number | null
  durationMicros: number | null
  eventCount: number
  sqlCount: number
  startedAt: string
  completed: boolean
}

/** GET /api/v1/traces/links (TE-04). */
export interface TraceLinks {
  /** URL template with a {traceId} placeholder; null when the OpenTelemetry bridge is off. */
  jaegerTraceUrl: string | null
}
