import type { Layer, ObservationType, TraceEvent, TraceStatus } from '@/types/trace'

/** Layer metadata: docs/FRONTEND_DESIGN_SYSTEM.md "Katman renkleri". Order = request depth. */
export const LAYER_META: Record<Layer, { label: string; color: string; description: string }> = {
  SERVLET: { label: 'Servlet / Tomcat', color: '#94a3b8', description: 'Tomcat worker thread, Servlet Filter zinciri' },
  SECURITY: { label: 'Spring Security', color: '#fb7146', description: 'SecurityFilterChain, authentication, authorization' },
  DISPATCHER: { label: 'DispatcherServlet', color: '#3b82f6', description: 'HandlerMapping, HandlerAdapter, message converter' },
  CONTROLLER: { label: 'Controller', color: '#38bdf8', description: '@RestController method' },
  VALIDATION: { label: 'Bean Validation', color: '#f59e0b', description: '@Valid / Jakarta Validation' },
  MAPPER: { label: 'Mapper', color: '#2dd4bf', description: 'MapStruct DTO ↔ entity' },
  SERVICE: { label: 'Service (proxy)', color: '#a78bfa', description: 'Spring proxy arkasındaki @Service' },
  TRANSACTION: { label: 'Transaction', color: '#fb923c', description: 'PlatformTransactionManager: begin / commit / rollback' },
  REPOSITORY: { label: 'Repository', color: '#4ade80', description: 'Spring Data JPA repository proxy' },
  HIBERNATE: { label: 'Hibernate', color: '#a3e635', description: 'Persistence context, flush, entity event' },
  JDBC: { label: 'JDBC', color: '#34d399', description: 'HikariCP bağlantısı + PostgreSQL driver' },
  DATABASE: { label: 'PostgreSQL', color: '#10b981', description: 'Veritabanı' },
  SERIALIZATION: { label: 'Serialization', color: '#f472b6', description: 'Jackson: nesne → JSON' },
}

export const OBSERVATION_META: Record<ObservationType, { label: string; short: string; colorVar: string; dash?: string }> = {
  OBSERVED: { label: 'Gözlemlendi', short: '●', colorVar: 'var(--ok)' },
  INFERRED: { label: 'Çıkarım', short: '○', colorVar: 'var(--warn)', dash: '6 4' },
  SIMULATED: { label: 'Simülasyon', short: '◌', colorVar: 'var(--sim)', dash: '2 4' },
}

export const STATUS_COLOR: Record<TraceStatus, string> = {
  STARTED: 'var(--accent-2)',
  SUCCESS: 'var(--ok)',
  FAILED: 'var(--err)',
  INFO: 'var(--muted)',
}

export interface TraceFilters {
  layers: Layer[]
  observationTypes: ObservationType[]
  statuses: TraceStatus[]
  text: string
  hideFilterChain: boolean
}

export const EMPTY_FILTERS: TraceFilters = {
  layers: [],
  observationTypes: [],
  statuses: [],
  text: '',
  hideFilterChain: true,
}

/** "Filter chain" events: one INFO event per security filter. Useful once, noisy afterwards. */
export function isFilterChainNoise(event: TraceEvent): boolean {
  return event.layer === 'SECURITY' && event.status === 'INFO'
}

export function applyFilters(events: TraceEvent[], filters: TraceFilters): TraceEvent[] {
  const text = filters.text.trim().toLowerCase()
  return events.filter((event) => {
    if (filters.hideFilterChain && isFilterChainNoise(event)) return false
    if (filters.layers.length && !filters.layers.includes(event.layer)) return false
    if (filters.observationTypes.length && !filters.observationTypes.includes(event.observationType)) return false
    if (filters.statuses.length && !filters.statuses.includes(event.status)) return false
    if (text) {
      const haystack = `${event.title} ${event.className ?? ''} ${event.methodName ?? ''} ${event.sqlStatement ?? ''}`
      if (!haystack.toLowerCase().includes(text)) return false
    }
    return true
  })
}

export interface TraceGroup {
  traceId: string
  events: TraceEvent[]
  method: string
  path: string
  httpStatus: number | null
  scenarioId: string | null
  sqlCount: number
  hasRollback: boolean
  completed: boolean
  startedAt: string
}

/** Groups streamed events into traces, ordered by first appearance; events inside a trace by sequence. */
export function groupByTrace(events: TraceEvent[]): TraceGroup[] {
  const groups = new Map<string, TraceEvent[]>()
  for (const event of events) {
    const list = groups.get(event.traceId)
    if (list) list.push(event)
    else groups.set(event.traceId, [event])
  }
  return [...groups.entries()].map(([traceId, list]) => {
    const sorted = [...list].sort((a, b) => a.sequence - b.sequence)
    const request = sorted.find((e) => e.eventType === 'HTTP_REQUEST')
    const response = sorted.find((e) => e.eventType === 'HTTP_RESPONSE')
    const [method = '?', ...rest] = (request?.title ?? '').split(' ')
    const status = response?.data?.['status']
    return {
      traceId,
      events: sorted,
      method,
      path: rest.join(' ') || '…',
      httpStatus: typeof status === 'number' ? status : parseStatus(response?.title),
      scenarioId: sorted[0]?.scenarioId ?? null,
      sqlCount: sorted.filter((e) => e.eventType === 'SQL').length,
      hasRollback: sorted.some((e) => e.eventType === 'TX_ROLLBACK'),
      completed: Boolean(response),
      startedAt: sorted[0]?.timestamp ?? '',
    }
  })
}

function parseStatus(title: string | undefined): number | null {
  const match = title ? /^(\d{3})\b/.exec(title) : null
  return match ? Number(match[1]) : null
}

export interface LayerTransition {
  from: Layer
  to: Layer
  count: number
  observationType: ObservationType
}

/**
 * The execution path as layer → layer transitions, in the order they really happened. Consecutive events in the
 * same layer collapse. An edge is INFERRED only if every event entering its target was inferred.
 */
export function layerPath(events: TraceEvent[]): { layers: Layer[]; transitions: LayerTransition[] } {
  const layers: Layer[] = []
  const transitions = new Map<string, LayerTransition>()
  let previous: Layer | null = null
  for (const event of events) {
    if (!layers.includes(event.layer)) layers.push(event.layer)
    if (previous && previous !== event.layer) {
      const key = `${previous}->${event.layer}`
      const existing = transitions.get(key)
      if (existing) {
        existing.count += 1
        if (event.observationType === 'OBSERVED') existing.observationType = 'OBSERVED'
      } else {
        transitions.set(key, { from: previous, to: event.layer, count: 1, observationType: event.observationType })
      }
    }
    previous = event.layer
  }
  return { layers, transitions: [...transitions.values()] }
}

/**
 * Longest OBSERVED duration per layer. Durations are INCLUSIVE (a controller's time contains the service's),
 * so they must not be summed — the UI labels this explicitly.
 */
export function durationByLayer(events: TraceEvent[]): { layer: Layer; micros: number }[] {
  const totals = new Map<Layer, number>()
  for (const event of events) {
    if (event.durationMicros && event.durationMicros > 0 && event.observationType === 'OBSERVED') {
      totals.set(event.layer, Math.max(totals.get(event.layer) ?? 0, event.durationMicros))
    }
  }
  return [...totals.entries()].map(([layer, micros]) => ({ layer, micros })).sort((a, b) => b.micros - a.micros)
}
