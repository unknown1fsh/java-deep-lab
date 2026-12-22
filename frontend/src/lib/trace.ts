import type { Layer, ObservationType, TraceEvent, TraceStatus } from '@/types/trace'

/**
 * Layer colors: docs/FRONTEND_DESIGN_SYSTEM.md "Katman renkleri". Order = request depth.
 * Labels and descriptions live in the i18n catalogs (lab.json `layers.*`, issue #33).
 */
export const LAYER_META: Record<Layer, { color: string }> = {
  CONTAINER: { color: '#a1a1aa' },
  SERVLET: { color: '#94a3b8' },
  SECURITY: { color: '#fb7146' },
  DISPATCHER: { color: '#3b82f6' },
  CONTROLLER: { color: '#38bdf8' },
  VALIDATION: { color: '#f59e0b' },
  MAPPER: { color: '#2dd7bf' },
  SERVICE: { color: '#a78bfa' },
  TRANSACTION: { color: '#fb923c' },
  REPOSITORY: { color: '#4ade80' },
  HIBERNATE: { color: '#a3e635' },
  JDBC: { color: '#34d399' },
  POOL: { color: '#22d3ee' },
  DATABASE: { color: '#10b981' },
  SERIALIZATION: { color: '#f472b6' },
}

/** Symbols and colors per observation type; labels live in i18n (lab.json `observations.*`). */
export const OBSERVATION_META: Record<ObservationType, { short: string; colorVar: string; dash?: string }> = {
  OBSERVED: { short: '●', colorVar: 'var(--ok)' },
  INFERRED: { short: '○', colorVar: 'var(--warn)', dash: '6 4' },
  SIMULATED: { short: '◌', colorVar: 'var(--sim)', dash: '2 4' },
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
 * How a graph node's events were obtained. SIMULATED only if every event is an educational simulation (e.g. the
 * Tomcat connector steps), INFERRED if none was observed, otherwise OBSERVED. Null for a layer with no events.
 */
export function layerObservation(events: TraceEvent[]): ObservationType | null {
  if (events.length === 0) return null
  if (events.every((e) => e.observationType === 'SIMULATED')) return 'SIMULATED'
  if (events.every((e) => e.observationType !== 'OBSERVED')) return 'INFERRED'
  return 'OBSERVED'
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
