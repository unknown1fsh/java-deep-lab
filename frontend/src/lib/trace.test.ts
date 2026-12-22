import { describe, expect, it } from 'vitest'
import type { TraceEvent } from '@/types/trace'
import { applyFilters, durationByLayer, EMPTY_FILTERS, groupByTrace, layerObservation, layerPath } from './trace'

let id = 0
function event(partial: Partial<TraceEvent>): TraceEvent {
  id += 1
  return {
    id,
    traceId: 't1',
    spanId: null,
    parentSpanId: null,
    sequence: id,
    labSessionId: 's',
    laboratoryId: null,
    scenarioId: null,
    eventType: 'NOTE',
    layer: 'SERVLET',
    title: 'x',
    className: null,
    methodName: null,
    timestamp: new Date(1_000 + id).toISOString(),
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
    ...partial,
  }
}

describe('trace utilities', () => {
  it('groups events per trace and reads method, path, status and SQL count', () => {
    const events = [
      event({ eventType: 'HTTP_REQUEST', title: 'GET /api/v1/products' }),
      event({ eventType: 'SQL', layer: 'JDBC' }),
      event({ traceId: 't2', eventType: 'HTTP_REQUEST', title: 'DELETE /api/v1/products/1' }),
      event({ eventType: 'HTTP_RESPONSE', title: '200 GET /api/v1/products', data: { status: 200 } }),
      event({ traceId: 't2', eventType: 'HTTP_RESPONSE', title: '403 DELETE /api/v1/products/1' }),
    ]
    const [first, second] = groupByTrace(events)
    expect(first).toMatchObject({
      traceId: 't1',
      method: 'GET',
      path: '/api/v1/products',
      httpStatus: 200,
      sqlCount: 1,
      completed: true,
    })
    expect(second).toMatchObject({ traceId: 't2', method: 'DELETE', httpStatus: 403, sqlCount: 0 })
  })

  it('hides the security filter chain by default and filters by layer and observation type', () => {
    const events = [
      event({ layer: 'SECURITY', status: 'INFO', title: 'CorsFilter' }),
      event({ layer: 'SECURITY', status: 'SUCCESS', title: 'Authentication succeeded' }),
      event({ layer: 'VALIDATION', observationType: 'INFERRED' }),
    ]
    expect(applyFilters(events, EMPTY_FILTERS)).toHaveLength(2)
    expect(applyFilters(events, { ...EMPTY_FILTERS, observationTypes: ['INFERRED'] })).toHaveLength(1)
    expect(applyFilters(events, { ...EMPTY_FILTERS, hideFilterChain: false, layers: ['SECURITY'] })).toHaveLength(2)
    expect(applyFilters(events, { ...EMPTY_FILTERS, text: 'authentication' })).toHaveLength(1)
  })

  it('derives layer transitions in execution order', () => {
    const { layers, transitions } = layerPath([
      event({ layer: 'SERVLET' }),
      event({ layer: 'CONTROLLER' }),
      event({ layer: 'SERVICE' }),
      event({ layer: 'CONTROLLER' }),
      event({ layer: 'SERVLET' }),
    ])
    expect(layers).toEqual(['SERVLET', 'CONTROLLER', 'SERVICE'])
    expect(transitions.map((t) => `${t.from}>${t.to}`)).toEqual([
      'SERVLET>CONTROLLER',
      'CONTROLLER>SERVICE',
      'SERVICE>CONTROLLER',
      'CONTROLLER>SERVLET',
    ])
  })

  it('reports the longest observed (inclusive) duration per layer, never a sum', () => {
    const result = durationByLayer([
      event({ layer: 'SERVICE', durationMicros: 500 }),
      event({ layer: 'SERVICE', durationMicros: 900 }),
      event({ layer: 'VALIDATION', durationMicros: 999_999, observationType: 'INFERRED' }),
    ])
    expect(result).toEqual([{ layer: 'SERVICE', micros: 900 }])
  })
})

describe('layerObservation', () => {
  it('is null for a layer that emitted nothing', () => {
    expect(layerObservation([])).toBeNull()
  })

  it('marks a layer SIMULATED only when every event is simulated', () => {
    const simulated = event({ layer: 'CONTAINER', observationType: 'SIMULATED' })
    expect(layerObservation([simulated, { ...simulated, id: 99 }])).toBe('SIMULATED')
    expect(layerObservation([simulated, event({ layer: 'CONTAINER', observationType: 'INFERRED' })])).toBe('INFERRED')
    expect(layerObservation([simulated, event({ layer: 'CONTAINER' })])).toBe('OBSERVED')
  })

  it('keeps INFERRED for layers without any observed event', () => {
    expect(layerObservation([event({ observationType: 'INFERRED' })])).toBe('INFERRED')
    expect(layerObservation([event({ observationType: 'INFERRED' }), event({})])).toBe('OBSERVED')
  })
})
