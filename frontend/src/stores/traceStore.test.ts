import { beforeEach, describe, expect, it } from 'vitest'
import type { TraceEvent } from '@/types/trace'
import { durationByLayer, groupByTrace, layerPath } from '@/lib/trace'
import { parseImportedTrace } from '@/lib/traceImport'
import { useTraceStore } from './traceStore'

/** A real backend export (the PATCH scenario contract fixture). */
const fixture = Object.values(
  import.meta.glob<{ format: string; events: TraceEvent[] }>('../../../contract/trace/fixtures/patch-product.json', {
    eager: true,
    import: 'default',
  }),
)[0]

/** Everything the workspace derives from a trace, minus the event ids (import remaps them). */
function traceViews(events: TraceEvent[]) {
  return {
    groups: groupByTrace(events).map(({ events: list, ...meta }) => ({ ...meta, titles: list.map((e) => e.title) })),
    path: layerPath(events),
    durations: durationByLayer(events),
  }
}

function importFixture() {
  const { events } = parseImportedTrace(JSON.stringify(fixture))
  useTraceStore.getState().importTrace(events)
  return events
}

describe('traceStore import (TE-02)', () => {
  beforeEach(() => {
    useTraceStore.getState().clear()
  })

  it('finds the fixture', () => {
    expect(fixture.events.length).toBeGreaterThan(0)
  })

  it('selects the imported trace for replay with fresh, collision-free ids', () => {
    const events = importFixture()
    const state = useTraceStore.getState()

    expect(state.mode).toBe('replay')
    expect(state.playing).toBe(false)
    expect(state.cursor).toBe(0)
    expect(state.selectedTraceId).toBe(events[0].traceId)
    expect(state.importedTraceIds).toEqual([events[0].traceId])
    // Negative ids can never collide with the server's positive ids, so SSE de-duplication
    // cannot silently drop imported events.
    expect(state.events.map((e) => e.id).every((id) => id < 0)).toBe(true)
    expect(state.events.map((e) => e.id)).toHaveLength(new Set(state.events.map((e) => e.id)).size)

    // Acceptance criterion: the imported trace renders the same graph and timeline.
    expect(traceViews(state.events)).toEqual(traceViews(events))
  })

  it('replaces the trace when the same file is imported again', () => {
    importFixture()
    importFixture()
    const state = useTraceStore.getState()
    expect(state.events).toHaveLength(fixture.events.length)
    expect(state.importedTraceIds).toHaveLength(1)
  })

  it('keeps the imported trace selected when live events arrive', () => {
    const events = importFixture()
    const live: TraceEvent = { ...events[0], id: 4242, traceId: 'live-trace' }
    useTraceStore.getState().addEvents([live])

    // Replay mode does not follow the newest trace — the imported one stays under the cursor.
    expect(useTraceStore.getState().selectedTraceId).toBe(events[0].traceId)
    expect(useTraceStore.getState().events).toHaveLength(fixture.events.length + 1)
  })
})

describe('traceStore dropped events (TE-08)', () => {
  const pending = () => useTraceStore.getState().droppedEvents - useTraceStore.getState().dismissedDrops

  it('counts only the drops reported after the last dismiss or clear', () => {
    const { setDroppedEvents, dismissDrops, clear } = useTraceStore.getState()
    setDroppedEvents(3)
    // The server sends a running total, so a repeated notice after a reconnect must not add up.
    setDroppedEvents(3)
    expect(pending()).toBe(3)

    dismissDrops()
    expect(pending()).toBe(0)

    setDroppedEvents(5)
    expect(pending()).toBe(2)

    clear()
    expect(pending()).toBe(0)
  })
})
