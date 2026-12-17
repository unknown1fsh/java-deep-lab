import { useMemo } from 'react'
import { applyFilters, groupByTrace, type TraceGroup } from '@/lib/trace'
import { useTraceStore } from '@/stores/traceStore'
import type { TraceEvent } from '@/types/trace'

export interface SelectedTrace {
  traces: TraceGroup[]
  trace: TraceGroup | null
  /** Events of the selected trace after filters. */
  visible: TraceEvent[]
  /** Index of the current event in {@link visible} (live mode: always the last one). */
  index: number
  current: TraceEvent | null
}

export function useSelectedTrace(): SelectedTrace {
  const events = useTraceStore((s) => s.events)
  const selectedTraceId = useTraceStore((s) => s.selectedTraceId)
  const filters = useTraceStore((s) => s.filters)
  const cursor = useTraceStore((s) => s.cursor)
  const mode = useTraceStore((s) => s.mode)

  const traces = useMemo(() => groupByTrace(events), [events])
  const trace = useMemo(
    () => traces.find((t) => t.traceId === selectedTraceId) ?? traces[traces.length - 1] ?? null,
    [traces, selectedTraceId],
  )
  const visible = useMemo(() => (trace ? applyFilters(trace.events, filters) : []), [trace, filters])
  const index = visible.length === 0 ? -1 : mode === 'live' ? visible.length - 1 : Math.min(cursor, visible.length - 1)
  return { traces, trace, visible, index, current: index >= 0 ? visible[index] : null }
}
