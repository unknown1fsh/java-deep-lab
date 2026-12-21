import { describe, expect, it } from 'vitest'
import type { TraceGroup } from '@/lib/trace'
import { alignTraces, compareTraces, eventKey, formatMicros, traceStats, updateColumns, updateFacts } from '@/lib/compareTraces'
import type { TraceEvent } from '@/types/trace'

let nextId = 1

/** Minimal builder: only the fields the comparison logic reads. */
function event(patch: Partial<TraceEvent>): TraceEvent {
  return {
    id: nextId++,
    traceId: 't',
    spanId: null,
    parentSpanId: null,
    sequence: nextId,
    labSessionId: null,
    laboratoryId: null,
    scenarioId: null,
    eventType: 'METHOD_ENTER',
    layer: 'SERVICE',
    title: 'step',
    className: 'com.javadeeplab.Example',
    methodName: 'step',
    timestamp: '2026-12-21T00:00:00Z',
    durationMicros: null,
    threadName: 'main',
    inputSummary: null,
    outputSummary: null,
    status: 'INFO',
    annotation: null,
    transactionId: null,
    transactionStatus: null,
    sqlStatement: null,
    queryParameters: null,
    explanation: null,
    educationalNote: null,
    sourceReference: null,
    observationType: 'OBSERVED',
    data: null,
    ...patch,
  }
}

function group(events: TraceEvent[], patch: Partial<TraceGroup> = {}): TraceGroup {
  return {
    traceId: 't',
    events,
    method: 'PUT',
    path: '/api/v1/products/3',
    httpStatus: 200,
    scenarioId: 'put-product',
    sqlCount: events.filter((e) => e.eventType === 'SQL').length,
    hasRollback: events.some((e) => e.eventType === 'TX_ROLLBACK'),
    completed: true,
    startedAt: '2026-12-21T00:00:00Z',
    ...patch,
  }
}

describe('eventKey', () => {
  it('keys SQL by its normalized statement, ignoring whitespace', () => {
    const a = event({ sqlStatement: 'update product\n   set price=? where (id)=?' })
    const b = event({ sqlStatement: 'update product set price=? where (id)=?' })
    expect(eventKey(a)).toBe(eventKey(b))
  })

  it('keys method calls by class and method, not by duration or span', () => {
    const a = event({ durationMicros: 10, spanId: 'aa' })
    const b = event({ durationMicros: 999, spanId: 'zz', sequence: 42 })
    expect(eventKey(a)).toBe(eventKey(b))
  })
})

describe('alignTraces', () => {
  it('pairs identical sequences row by row', () => {
    const left = [event({ methodName: 'findOne' }), event({ methodName: 'save' })]
    const right = [event({ methodName: 'findOne' }), event({ methodName: 'save' })]
    const rows = alignTraces(left, right)
    expect(rows).toHaveLength(2)
    expect(rows.every((row) => row.left && row.right)).toBe(true)
  })

  it('keeps extra work on its own side, in order', () => {
    const left = [
      event({ methodName: 'findOne' }),
      event({ methodName: 'validate', className: 'c.Validator' }),
      event({ methodName: 'save' }),
    ]
    const right = [event({ methodName: 'findOne' }), event({ methodName: 'save' })]
    const rows = alignTraces(left, right)
    // The validator only exists on the left; the shared steps still pair up.
    expect(rows).toEqual([
      { left: left[0], right: right[0] },
      { left: left[1], right: null },
      { left: left[2], right: right[1] },
    ])
  })

  it('keeps insertion order stable when both sides have extra steps', () => {
    const left = [event({ methodName: 'a' }), event({ methodName: 'shared' }), event({ methodName: 'b' })]
    const right = [event({ methodName: 'c' }), event({ methodName: 'shared' })]
    const rows = alignTraces(left, right)
    expect(rows.map((row) => [row.left?.methodName ?? null, row.right?.methodName ?? null])).toEqual([
      ['a', null],
      [null, 'c'],
      ['shared', 'shared'],
      ['b', null],
    ])
  })

  it('aligns an empty side without matching anything', () => {
    const rows = alignTraces([event({ methodName: 'a' })], [])
    expect(rows).toEqual([{ left: expect.anything(), right: null }])
  })
})

describe('updateColumns', () => {
  it('extracts the columns of a full UPDATE', () => {
    expect(updateColumns('update product set name=?, price=?, stock_quantity=? where (id)=?')).toEqual([
      'name',
      'price',
      'stock_quantity',
    ])
  })

  it('ignores selects and other verbs', () => {
    expect(updateFacts([event({ sqlStatement: 'select p1_0.id from product p1_0' })])).toEqual({
      columns: [],
      statementCount: 0,
    })
  })

  it('unions columns across multiple UPDATE statements, keeping first appearance', () => {
    const facts = updateFacts([
      event({ sqlStatement: 'update product set price=? where (id)=?' }),
      event({ sqlStatement: 'update product set price=?, name=? where (id)=?' }),
    ])
    expect(facts).toEqual({ columns: ['price', 'name'], statementCount: 2 })
  })
})

describe('traceStats and compareTraces', () => {
  const putTrace = group(
    [
      event({ eventType: 'HTTP_REQUEST', layer: 'SERVLET', title: 'PUT /api/v1/products/3', className: null, methodName: null }),
      event({
        eventType: 'SQL',
        layer: 'JDBC',
        title: 'update product',
        className: null,
        methodName: null,
        sqlStatement: 'update product set name=?, price=?, stock_quantity=? where (id)=?',
      }),
      event({ eventType: 'TX_COMMIT', layer: 'TRANSACTION', title: 'TX-1 commit', className: null, methodName: null }),
      event({
        eventType: 'HTTP_RESPONSE',
        layer: 'SERVLET',
        title: '200 PUT /api/v1/products/3',
        className: null,
        methodName: null,
        durationMicros: 15_400,
      }),
    ],
    { method: 'PUT', scenarioId: 'put-product' },
  )
  const patchTrace = group(
    [
      event({
        eventType: 'HTTP_REQUEST',
        layer: 'SERVLET',
        title: 'PATCH /api/v1/products/3',
        className: null,
        methodName: null,
      }),
      event({
        eventType: 'SQL',
        layer: 'JDBC',
        title: 'update product',
        className: null,
        methodName: null,
        sqlStatement: 'update product set price=? where (id)=?',
      }),
      event({
        eventType: 'SQL',
        layer: 'JDBC',
        title: 'select',
        className: null,
        methodName: null,
        sqlStatement: 'select p1_0.id from product p1_0',
      }),
      event({ eventType: 'TX_COMMIT', layer: 'TRANSACTION', title: 'TX-1 commit', className: null, methodName: null }),
      event({
        eventType: 'HTTP_RESPONSE',
        layer: 'SERVLET',
        title: '200 PATCH /api/v1/products/3',
        className: null,
        methodName: null,
        durationMicros: 9_100,
      }),
    ],
    { method: 'PATCH', scenarioId: 'patch-product' },
  )

  it('collects query count, duration, transaction outcome and UPDATE columns per trace', () => {
    const put = traceStats(putTrace)
    expect(put.sqlCount).toBe(1)
    expect(put.durationMicros).toBe(15_400)
    expect(put.committed).toBe(true)
    expect(put.rolledBack).toBe(false)
    expect(put.updateColumns).toEqual(['name', 'price', 'stock_quantity'])
    expect(traceStats(patchTrace).updateColumns).toEqual(['price'])
  })

  it('the comparison pairs shared work and reports the matched count', () => {
    const comparison = compareTraces(putTrace, patchTrace)
    // The two different UPDATE statements stay on their own sides; the commit and one HTTP_RESPONSE pair up
    // only if identical — here the response titles differ (PUT vs PATCH), so both stay unpaired.
    const unpaired = comparison.rows.filter((row) => !row.left || !row.right)
    expect(unpaired.length).toBeGreaterThan(0)
    expect(comparison.matchedCount + unpaired.length).toBe(comparison.rows.length)
    expect(comparison.left.updateColumns).not.toEqual(comparison.right.updateColumns)
  })
})

describe('formatMicros', () => {
  it('formats below a millisecond in microseconds and above in milliseconds', () => {
    expect(formatMicros(987)).toBe('987 µs')
    expect(formatMicros(15_400)).toBe('15.4 ms')
    expect(formatMicros(null)).toBe('—')
  })

  it('formats the decimal separator for the selected locale', () => {
    expect(formatMicros(15_400, 'tr')).toBe('15,4 ms')
  })
})
