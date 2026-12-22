import { describe, expect, it } from 'vitest'
import { traceLink } from './queries'

describe('traceLink', () => {
  it('fills the trace id into the template', () => {
    expect(traceLink('http://localhost:16686/trace/{traceId}', 'abc123')).toBe('http://localhost:16686/trace/abc123')
  })

  it('gives no link when the OpenTelemetry bridge is off', () => {
    expect(traceLink(null, 'abc123')).toBeNull()
    expect(traceLink(undefined, 'abc123')).toBeNull()
  })
})
