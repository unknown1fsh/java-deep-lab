export const LAYERS = [
  'SERVLET', 'SECURITY', 'DISPATCHER', 'CONTROLLER', 'VALIDATION', 'MAPPER', 'SERVICE', 'TRANSACTION',
  'REPOSITORY', 'HIBERNATE', 'JDBC', 'DATABASE', 'SERIALIZATION',
] as const
export type Layer = (typeof LAYERS)[number]

export type EventType =
  | 'HTTP_REQUEST' | 'SECURITY' | 'HANDLER' | 'BODY_READ' | 'VALIDATION' | 'METHOD_ENTER' | 'METHOD_EXIT'
  | 'TX_BEGIN' | 'TX_COMMIT' | 'TX_ROLLBACK' | 'SQL' | 'JDBC' | 'ENTITY_EVENT' | 'SERIALIZATION'
  | 'EXCEPTION' | 'HTTP_RESPONSE' | 'NOTE'

export type TraceStatus = 'STARTED' | 'SUCCESS' | 'FAILED' | 'INFO'
export type ObservationType = 'OBSERVED' | 'INFERRED' | 'SIMULATED'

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
  queryParameters: string | null  // backend formats it, e.g. "[775.25, 3]"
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
