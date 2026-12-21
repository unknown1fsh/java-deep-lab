import { describe, expect, it } from 'vitest'
import type { TraceEvent } from '@/types/trace'
import { durationByLayer, groupByTrace, layerPath } from './trace'
import { parseImportedTrace, TRACE_EXPORT_FORMAT, TraceImportError } from './traceImport'

/** The fixtures are real backend exports — exactly what an import receives (TE-02). */
const fixtures = Object.entries(
  import.meta.glob<{ format: string; events: TraceEvent[] }>('../../../contract/trace/fixtures/*.json', {
    eager: true,
    import: 'default',
  }),
).map(([path, data]) => [path.split('/').pop()!, data] as const)

/** Everything the workspace derives from a trace, minus the event ids (import remaps them). */
function traceViews(events: TraceEvent[]) {
  return {
    groups: groupByTrace(events).map(({ events: list, ...meta }) => ({ ...meta, titles: list.map((e) => e.title) })),
    path: layerPath(events),
    durations: durationByLayer(events),
  }
}

function expectImportError(text: string, key: string) {
  try {
    parseImportedTrace(text)
    expect.unreachable('parseImportedTrace should have thrown')
  } catch (error) {
    expect(error).toBeInstanceOf(TraceImportError)
    expect((error as TraceImportError).key).toBe(key)
  }
}

describe('parseImportedTrace', () => {
  it('finds the shared contract fixtures', () => {
    expect(fixtures.length).toBeGreaterThan(0)
  })

  it.each(fixtures)('%s round-trips into the same graph and timeline', (_name, data) => {
    const imported = parseImportedTrace(JSON.stringify(data))
    expect(imported.events).toHaveLength(data.events.length)
    expect(imported.traceId).toBe(data.events[0].traceId)
    // Acceptance criterion: the imported trace must produce exactly the views a live one would.
    expect(traceViews(imported.events)).toEqual(traceViews(data.events))
  })

  it('rejects a file that is not JSON', () => {
    expectImportError('this is not json at all', 'importErrors.notJson')
  })

  it('rejects a file with the wrong or missing format string', () => {
    expectImportError('{"format":"something-else","events":[]}', 'importErrors.notTrace')
    expectImportError('{"events":[]}', 'importErrors.notTrace')
    expectImportError('[]', 'importErrors.notTrace')
  })

  it('rejects an export without events', () => {
    expectImportError(`{"format":"${TRACE_EXPORT_FORMAT}","events":[]}`, 'importErrors.noEvents')
    expectImportError(`{"format":"${TRACE_EXPORT_FORMAT}"}`, 'importErrors.noEvents')
  })

  it('rejects an event with a missing, mistyped or unknown enum field', () => {
    const valid = JSON.stringify(fixtures[0][1].events[0])
    const event = JSON.parse(valid) as Record<string, unknown>

    delete event.layer
    expectImportError(exportWith(event), 'importErrors.invalidEvent')

    event.layer = 'TROPOSPHERE'
    expectImportError(exportWith(event), 'importErrors.invalidEvent')

    event.layer = 7
    expectImportError(exportWith(event), 'importErrors.invalidEvent')

    delete event.layer
    event.eventType = 'NOT_AN_EVENT_TYPE'
    expectImportError(exportWith(event), 'importErrors.invalidEvent')
  })

  it('rejects a nullable field with the wrong type', () => {
    const event = JSON.parse(JSON.stringify(fixtures[0][1].events[0])) as Record<string, unknown>
    event.spanId = 12345
    expectImportError(exportWith(event), 'importErrors.invalidEvent')
    event.spanId = null
    event.durationMicros = 'soon'
    expectImportError(exportWith(event), 'importErrors.invalidEvent')
  })

  it('rejects events that do not belong to one trace', () => {
    const [first, second] = fixtures[0][1].events
    const mixed = exportWith({ ...second, traceId: 'another-trace' }, first)
    expectImportError(mixed, 'importErrors.traceMismatch')
  })
})

function exportWith(...events: object[]) {
  return JSON.stringify({ format: TRACE_EXPORT_FORMAT, events })
}
